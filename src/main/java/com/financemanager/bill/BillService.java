package com.financemanager.bill;

import com.financemanager.account.AccountService;
import com.financemanager.category.CategoryService;
import com.financemanager.common.exception.ConflictException;
import com.financemanager.common.exception.ResourceNotFoundException;
import com.financemanager.recurring.RecurrenceCalculator;
import com.financemanager.transaction.Transaction;
import com.financemanager.transaction.TransactionRepository;
import com.financemanager.transaction.TransactionResponse;
import com.financemanager.transaction.TransactionStatus;
import com.financemanager.transaction.TransactionType;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

@Service
public class BillService {

	static final int DUE_SOON_DAYS = 7;

	private final BillRepository billRepository;
	private final TransactionRepository transactionRepository;
	private final AccountService accountService;
	private final CategoryService categoryService;
	private final Clock clock;

	public BillService(BillRepository billRepository, TransactionRepository transactionRepository,
			AccountService accountService, CategoryService categoryService, Clock clock) {
		this.categoryService = categoryService;
		this.billRepository = billRepository;
		this.transactionRepository = transactionRepository;
		this.accountService = accountService;
		this.clock = clock;
	}

	public BillResponse create(String userId, BillRequest request) {
		accountService.requireActive(userId, request.accountId());
		categoryService.requireExpense(userId, request.categoryId());
		Bill bill = new Bill();
		bill.setUserId(userId);
		bill.setStatus(BillPaymentState.PENDING);
		bill.setCreatedAt(Instant.now());
		return save(bill, request);
	}

	public List<BillResponse> list(String userId) {
		return userBills(userId).stream().map(this::toResponse).toList();
	}

	/** Unpaid bills that are not yet overdue, soonest first. */
	public List<BillResponse> upcoming(String userId) {
		return unpaidSorted(userId).stream().filter(b -> !isOverdue(b)).map(this::toResponse).toList();
	}

	public List<BillResponse> overdue(String userId) {
		return unpaidSorted(userId).stream().filter(this::isOverdue).map(this::toResponse).toList();
	}

	public BillResponse get(String userId, String id) {
		return toResponse(findOwned(userId, id));
	}

	/** Editing re-anchors the schedule to the chosen due date, like the frontend. */
	public BillResponse update(String userId, String id, BillRequest request) {
		Bill bill = findOwned(userId, id);
		accountService.requireActive(userId, request.accountId());
		categoryService.requireExpense(userId, request.categoryId());
		return save(bill, request);
	}

	public void delete(String userId, String id) {
		billRepository.delete(findOwned(userId, id));
	}

	/**
	 * Pays the current cycle: creates the expense transaction (the account balance follows from it), then marks a
	 * one-time bill paid or moves a recurring bill to its next due date. The transaction key "bill:<id>:<dueDate>"
	 * makes the payment exactly-once: a retry after a crash finds the key, creates nothing and only finishes the bill
	 * update. expectedDueDate (optional) is the cycle the caller meant to pay: if the bill has moved on since, nothing
	 * is paid (409), so a double submit cannot pay the next cycle. This is the only payment workflow.
	 */
	public BillResponse pay(String userId, String id, LocalDate expectedDueDate) {
		Bill bill = findOwned(userId, id);
		if (bill.getStatus() == BillPaymentState.PAID) {
			throw new ConflictException("This bill is already paid");
		}
		if (expectedDueDate != null && !expectedDueDate.equals(bill.getDueDate())) {
			throw new ConflictException("This bill cycle was already paid or the bill has changed");
		}
		accountService.requireActive(userId, bill.getAccountId());
		LocalDate today = today();
		LocalDate paidDueDate = bill.getDueDate();
		String key = paymentKey(bill.getId(), paidDueDate);
		if (!transactionRepository.existsByUserIdAndSourceKey(userId, key)) {
			try {
				transactionRepository.save(paymentTransaction(bill, today, key));
			} catch (DuplicateKeyException ignored) {
				// recorded concurrently by an identical request
			}
		}
		LocalDate nextDueDate = bill.getFrequency() == BillFrequency.ONE_TIME ? null
				: RecurrenceCalculator.firstOccurrenceAfter(bill.getStartDate(), bill.getFrequency().schedule(), paidDueDate);
		// The cycle moves on in one atomic step, so of two concurrent requests only one can advance the bill.
		if (!billRepository.applyPayment(id, userId, paidDueDate, nextDueDate, today)) {
			throw new ConflictException("This bill cycle was already paid or the bill has changed");
		}
		return toResponse(findOwned(userId, id));
	}

	/** Payment history: the expense transactions created by paying this bill, newest first. */
	public List<TransactionResponse> payments(String userId, String id) {
		findOwned(userId, id);
		return transactionRepository.findByUserIdAndSourceKeyStartingWith(userId, "bill:" + id + ":").stream()
				.sorted(Comparator.comparing(Transaction::getDate).reversed())
				.map(TransactionResponse::from).toList();
	}

	private BillResponse save(Bill bill, BillRequest request) {
		bill.setName(request.name().trim());
		bill.setAmount(request.amount());
		bill.setCategoryId(request.categoryId());
		bill.setAccountId(request.accountId());
		bill.setDueDate(request.dueDate());
		bill.setStartDate(request.dueDate());
		bill.setFrequency(request.frequency());
		bill.setNotes(request.notes() == null ? "" : request.notes().trim());
		bill.setUpdatedAt(Instant.now());
		return toResponse(billRepository.save(bill));
	}

	private Transaction paymentTransaction(Bill bill, LocalDate today, String key) {
		Instant now = Instant.now();
		Transaction t = new Transaction();
		t.setUserId(bill.getUserId());
		t.setTitle(bill.getName());
		t.setAmount(bill.getAmount());
		t.setType(TransactionType.EXPENSE);
		t.setCategoryId(bill.getCategoryId());
		t.setAccountId(bill.getAccountId());
		t.setDate(today);
		t.setDescription(bill.getNotes() == null || bill.getNotes().isBlank() ? "Bill payment"
				: "Bill payment: " + bill.getNotes());
		t.setStatus(TransactionStatus.COMPLETED);
		t.setSourceKey(key);
		t.setCreatedAt(now);
		t.setUpdatedAt(now);
		return t;
	}

	private static String paymentKey(String billId, LocalDate dueDate) {
		return "bill:" + billId + ":" + dueDate;
	}

	private List<Bill> userBills(String userId) {
		return billRepository.findByUserId(userId).stream().sorted(Comparator.comparing(Bill::getDueDate)).toList();
	}

	private List<Bill> unpaidSorted(String userId) {
		return userBills(userId).stream().filter(b -> b.getStatus() != BillPaymentState.PAID).toList();
	}

	private boolean isOverdue(Bill bill) {
		return bill.getDueDate().isBefore(today());
	}

	private BillResponse toResponse(Bill bill) {
		return BillResponse.from(bill, displayStatus(bill));
	}

	private BillDisplayStatus displayStatus(Bill bill) {
		if (bill.getStatus() == BillPaymentState.PAID) {
			return BillDisplayStatus.PAID;
		}
		long daysUntilDue = ChronoUnit.DAYS.between(today(), bill.getDueDate());
		if (daysUntilDue < 0) {
			return BillDisplayStatus.OVERDUE;
		}
		return daysUntilDue <= DUE_SOON_DAYS ? BillDisplayStatus.DUE_SOON : BillDisplayStatus.UPCOMING;
	}

	private Bill findOwned(String userId, String id) {
		return billRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
	}

	private LocalDate today() {
		return LocalDate.now(clock);
	}
}
