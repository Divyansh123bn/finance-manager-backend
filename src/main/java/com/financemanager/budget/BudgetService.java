package com.financemanager.budget;

import com.financemanager.category.CategoryService;
import com.financemanager.common.exception.DuplicateResourceException;
import com.financemanager.common.exception.InvalidRequestException;
import com.financemanager.common.exception.ResourceNotFoundException;
import com.financemanager.transaction.Transaction;
import com.financemanager.transaction.TransactionFilter;
import com.financemanager.transaction.TransactionRepository;
import com.financemanager.transaction.TransactionType;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
public class BudgetService {

	private static final int DEFAULT_ALERT_THRESHOLD = 75;
	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	private final BudgetRepository budgetRepository;
	private final TransactionRepository transactionRepository;
	private final CategoryService categoryService;

	public BudgetService(BudgetRepository budgetRepository, TransactionRepository transactionRepository,
			CategoryService categoryService) {
		this.categoryService = categoryService;
		this.budgetRepository = budgetRepository;
		this.transactionRepository = transactionRepository;
	}

	public BudgetResponse create(String userId, BudgetRequest request) {
		Budget budget = new Budget();
		budget.setUserId(userId);
		budget.setCreatedAt(Instant.now());
		return save(budget, request);
	}

	public List<BudgetResponse> list(String userId) {
		return budgetRepository.findByUserId(userId).stream()
				.sorted(Comparator.comparing(Budget::getStartDate).reversed().thenComparing(Budget::getName))
				.map(b -> toResponse(userId, b)).toList();
	}

	public BudgetResponse get(String userId, String id) {
		return toResponse(userId, findOwned(userId, id));
	}

	public BudgetResponse update(String userId, String id, BudgetRequest request) {
		Budget existing = findOwned(userId, id);
		// Work on a copy so a rejected update never alters the loaded document.
		Budget budget = new Budget();
		budget.setId(existing.getId());
		budget.setUserId(existing.getUserId());
		budget.setCreatedAt(existing.getCreatedAt());
		return save(budget, request);
	}

	public void delete(String userId, String id) {
		budgetRepository.delete(findOwned(userId, id));
	}

	private BudgetResponse save(Budget budget, BudgetRequest request) {
		budget.setName(request.name().trim());
		budget.setCategoryId(request.categoryId());
		budget.setAmount(request.amount());
		budget.setPeriod(request.period());
		budget.setAlertThreshold(request.alertThreshold() == null ? DEFAULT_ALERT_THRESHOLD : request.alertThreshold());
		applyRange(budget, request);
		categoryService.requireExpense(budget.getUserId(), request.categoryId());
		assertNoConflict(budget);
		budget.setUpdatedAt(Instant.now());
		return toResponse(budget.getUserId(), budgetRepository.save(budget));
	}

	private static void applyRange(Budget budget, BudgetRequest request) {
		switch (request.period()) {
			case MONTHLY -> {
				require(request.month() != null, "Select a month");
				require(request.year() != null, "Select a valid year");
				YearMonth month = YearMonth.of(request.year(), request.month());
				budget.setMonth(request.month());
				budget.setYear(request.year());
				budget.setStartDate(month.atDay(1));
				budget.setEndDate(month.atEndOfMonth());
			}
			case YEARLY -> {
				require(request.year() != null, "Select a valid year");
				budget.setMonth(null);
				budget.setYear(request.year());
				budget.setStartDate(LocalDate.of(request.year(), 1, 1));
				budget.setEndDate(LocalDate.of(request.year(), 12, 31));
			}
		}
	}

	/** Same category + same period + same year (+ month for monthly budgets) is a duplicate. */
	private void assertNoConflict(Budget candidate) {
		boolean conflict = budgetRepository.findByUserId(candidate.getUserId()).stream()
				.filter(other -> !Objects.equals(other.getId(), candidate.getId()))
				.filter(other -> other.getCategoryId().equals(candidate.getCategoryId()))
				.filter(other -> other.getPeriod() == candidate.getPeriod())
				.anyMatch(other -> Objects.equals(other.getYear(), candidate.getYear())
						&& Objects.equals(other.getMonth(), candidate.getMonth()));
		if (conflict) {
			throw new DuplicateResourceException("A budget for this category and period already exists");
		}
	}

	private Budget findOwned(String userId, String id) {
		return budgetRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new ResourceNotFoundException("Budget not found"));
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new InvalidRequestException(message);
		}
	}

	/**
	 * Status from the exact amounts, never from the rounded display percent: 99.996% stays below 100%, and spending of
	 * exactly the threshold share counts as a warning. EXCEEDED at 100% (spent equals the budget), like the frontend.
	 */
	static BudgetStatus statusFor(BigDecimal spent, BigDecimal amount, int alertThreshold) {
		if (spent.compareTo(amount) >= 0) {
			return BudgetStatus.EXCEEDED;
		}
		return spent.multiply(HUNDRED).compareTo(amount.multiply(BigDecimal.valueOf(alertThreshold))) >= 0
				? BudgetStatus.WARNING : BudgetStatus.NORMAL;
	}

	/** Only EXPENSE transactions in the budget's category and date range count towards spending. */
	private BudgetResponse toResponse(String userId, Budget b) {
		BigDecimal spent = transactionRepository.search(userId, new TransactionFilter(TransactionType.EXPENSE, null,
						b.getCategoryId(), b.getStartDate(), b.getEndDate())).stream()
				.map(Transaction::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
		BigDecimal remaining = b.getAmount().subtract(spent);
		BigDecimal overspent = remaining.signum() < 0 ? remaining.negate() : BigDecimal.ZERO.setScale(2);
		BigDecimal percent = spent.multiply(HUNDRED).divide(b.getAmount(), 2, RoundingMode.HALF_UP);
		BudgetStatus status = statusFor(spent, b.getAmount(), b.getAlertThreshold());
		return new BudgetResponse(b.getId(), b.getName(), b.getCategoryId(), b.getAmount(), b.getPeriod(), b.getMonth(),
				b.getYear(), b.getStartDate(), b.getEndDate(), b.getAlertThreshold(), spent, remaining, overspent,
				percent, status, b.getCreatedAt(), b.getUpdatedAt());
	}
}
