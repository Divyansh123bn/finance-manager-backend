package com.financemanager.data;

import com.financemanager.account.Account;
import com.financemanager.account.AccountRepository;
import com.financemanager.account.AccountResponse;
import com.financemanager.account.AccountService;
import com.financemanager.account.AccountType;
import com.financemanager.bill.Bill;
import com.financemanager.bill.BillPaymentState;
import com.financemanager.bill.BillRepository;
import com.financemanager.bill.BillResponse;
import com.financemanager.bill.BillService;
import com.financemanager.budget.Budget;
import com.financemanager.budget.BudgetPeriod;
import com.financemanager.budget.BudgetRepository;
import com.financemanager.budget.BudgetResponse;
import com.financemanager.budget.BudgetService;
import com.financemanager.category.Category;
import com.financemanager.category.CategoryRepository;
import com.financemanager.category.CategoryResponse;
import com.financemanager.category.CategoryService;
import com.financemanager.common.exception.InvalidRequestException;
import com.financemanager.data.BackupFile.Data;
import com.financemanager.data.BackupFile.ImportResult;
import com.financemanager.goal.ContributionResponse;
import com.financemanager.goal.Goal;
import com.financemanager.goal.GoalContribution;
import com.financemanager.goal.GoalContributionRepository;
import com.financemanager.goal.GoalRepository;
import com.financemanager.goal.GoalResponse;
import com.financemanager.goal.GoalService;
import com.financemanager.goal.GoalStatus;
import com.financemanager.recurring.RecurrenceCalculator;
import com.financemanager.recurring.Recurring;
import com.financemanager.recurring.RecurringRepository;
import com.financemanager.recurring.RecurringResponse;
import com.financemanager.recurring.RecurringService;
import com.financemanager.settings.SettingsData;
import com.financemanager.settings.SettingsService;
import com.financemanager.transaction.Transaction;
import com.financemanager.transaction.TransactionFilter;
import com.financemanager.transaction.TransactionRepository;
import com.financemanager.transaction.TransactionResponse;
import com.financemanager.transaction.TransactionService;
import com.financemanager.transaction.TransactionStatus;
import com.financemanager.transaction.TransactionType;
import com.financemanager.transfer.Transfer;
import com.financemanager.transfer.TransferRepository;
import com.financemanager.transfer.TransferResponse;
import com.financemanager.transfer.TransferService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Export, import and clear of everything one user owns. Import replaces the user's data: the whole file is
 * validated first (nothing is touched if anything is wrong), ids are regenerated and every reference, including
 * the "recurring:<id>:<date>", "bill:<id>:<date>" and "initial:<goalId>" keys, is remapped. If writing fails,
 * the previous data is restored.
 */
@Service
public class DataService {

	private static final int MAX_RECORDS = 50_000;
	private static final int MAX_REPORTED_ERRORS = 8;
	private static final Pattern COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");

	private final CategoryService categoryService;
	private final AccountService accountService;
	private final TransactionService transactionService;
	private final TransferService transferService;
	private final BudgetService budgetService;
	private final RecurringService recurringService;
	private final BillService billService;
	private final GoalService goalService;
	private final SettingsService settingsService;
	private final CategoryRepository categoryRepository;
	private final AccountRepository accountRepository;
	private final TransactionRepository transactionRepository;
	private final TransferRepository transferRepository;
	private final BudgetRepository budgetRepository;
	private final RecurringRepository recurringRepository;
	private final BillRepository billRepository;
	private final GoalRepository goalRepository;
	private final GoalContributionRepository contributionRepository;
	private final Validator validator;

	public DataService(CategoryService categoryService, AccountService accountService,
			TransactionService transactionService, TransferService transferService, BudgetService budgetService,
			RecurringService recurringService, BillService billService, GoalService goalService,
			SettingsService settingsService, CategoryRepository categoryRepository,
			AccountRepository accountRepository, TransactionRepository transactionRepository,
			TransferRepository transferRepository, BudgetRepository budgetRepository,
			RecurringRepository recurringRepository, BillRepository billRepository, GoalRepository goalRepository,
			GoalContributionRepository contributionRepository, Validator validator) {
		this.categoryService = categoryService;
		this.accountService = accountService;
		this.transactionService = transactionService;
		this.transferService = transferService;
		this.budgetService = budgetService;
		this.recurringService = recurringService;
		this.billService = billService;
		this.goalService = goalService;
		this.settingsService = settingsService;
		this.categoryRepository = categoryRepository;
		this.accountRepository = accountRepository;
		this.transactionRepository = transactionRepository;
		this.transferRepository = transferRepository;
		this.budgetRepository = budgetRepository;
		this.recurringRepository = recurringRepository;
		this.billRepository = billRepository;
		this.goalRepository = goalRepository;
		this.contributionRepository = contributionRepository;
		this.validator = validator;
	}

	public BackupFile export(String userId) {
		Data data = new Data(
				categoryService.list(userId),
				accountService.list(userId),
				transactionService.list(userId, new TransactionFilter(null, null, null, null, null)),
				transferService.list(userId),
				budgetService.list(userId),
				recurringService.list(userId),
				billService.list(userId),
				goalService.list(userId),
				goalService.listAllEntries(userId));
		return new BackupFile(BackupFile.FORMAT, BackupFile.VERSION, Instant.now(), settingsService.get(userId), data);
	}

	/** Deletes all the user's financial data and restores the default categories. Settings are kept. */
	public void clear(String userId) {
		wipe(userId);
		categoryService.seedDefaults(userId);
	}

	public ImportResult importData(String userId, BackupFile file) {
		Plan plan = validateAndPlan(userId, file);
		SettingsData settings = validatedSettings(userId, file.settings());

		Snapshot snapshot = snapshot(userId);
		try {
			wipe(userId);
			persist(plan);
		} catch (RuntimeException ex) {
			wipe(userId);
			persist(snapshot.asPlan());
			throw ex;
		}
		if (settings != null) {
			settingsService.update(userId, settings);
		}
		return new ImportResult(plan.categories.size(), plan.accounts.size(), plan.transactions.size(),
				plan.transfers.size(), plan.budgets.size(), plan.recurring.size(), plan.bills.size(),
				plan.goals.size(), plan.contributions.size());
	}

	// ---- storage -------------------------------------------------------------------------------------------

	private record Plan(List<Category> categories, List<Account> accounts, List<Transaction> transactions,
			List<Transfer> transfers, List<Budget> budgets, List<Recurring> recurring, List<Bill> bills,
			List<Goal> goals, List<GoalContribution> contributions) {
	}

	private record Snapshot(Plan plan) {
		Plan asPlan() {
			return plan;
		}
	}

	private Snapshot snapshot(String userId) {
		return new Snapshot(new Plan(categoryRepository.findByUserId(userId), accountRepository.findByUserId(userId),
				transactionRepository.search(userId, new TransactionFilter(null, null, null, null, null)),
				transferRepository.findByUserId(userId), budgetRepository.findByUserId(userId),
				recurringRepository.findByUserId(userId), billRepository.findByUserId(userId),
				goalRepository.findByUserId(userId), contributionRepository.findByUserId(userId)));
	}

	private void wipe(String userId) {
		contributionRepository.deleteByUserId(userId);
		goalRepository.deleteByUserId(userId);
		billRepository.deleteByUserId(userId);
		recurringRepository.deleteByUserId(userId);
		budgetRepository.deleteByUserId(userId);
		transferRepository.deleteByUserId(userId);
		transactionRepository.deleteByUserId(userId);
		accountRepository.deleteByUserId(userId);
		categoryRepository.deleteByUserId(userId);
	}

	private void persist(Plan plan) {
		categoryRepository.saveAll(plan.categories);
		accountRepository.saveAll(plan.accounts);
		transactionRepository.saveAll(plan.transactions);
		transferRepository.saveAll(plan.transfers);
		budgetRepository.saveAll(plan.budgets);
		recurringRepository.saveAll(plan.recurring);
		billRepository.saveAll(plan.bills);
		goalRepository.saveAll(plan.goals);
		contributionRepository.saveAll(plan.contributions);
	}

	// ---- validation and id remapping -------------------------------------------------------------------------

	/** A backup from a fresh install has a blank profile; the account's own name and email fill the gaps. */
	private SettingsData validatedSettings(String userId, SettingsData settings) {
		if (settings == null) {
			return null;
		}
		if (settings.profile() != null && (settings.profile().fullName() == null || settings.profile().fullName().isBlank())) {
			SettingsData.Profile own = settingsService.get(userId).profile();
			String email = settings.profile().email() == null || settings.profile().email().isBlank() ? own.email() : settings.profile().email();
			settings = new SettingsData(new SettingsData.Profile(own.fullName(), email, settings.profile().phone(),
					settings.profile().avatarUrl()), settings.appearance(), settings.regional(), settings.notifications(),
					settings.preferences());
		}
		var violations = validator.validate(settings);
		if (!violations.isEmpty()) {
			ConstraintViolation<SettingsData> first = violations.iterator().next();
			throw new InvalidRequestException("Invalid settings in backup: " + first.getPropertyPath() + " "
					+ first.getMessage());
		}
		return settingsService.validated(settings);
	}

	private Plan validateAndPlan(String userId, BackupFile file) {
		if (file == null || !BackupFile.FORMAT.equals(file.format())) {
			throw new InvalidRequestException("This is not a Finance Manager backup file.");
		}
		if (file.version() == null || file.version() != BackupFile.VERSION) {
			throw new InvalidRequestException("Backup version " + file.version()
					+ " is not supported (this app reads version " + BackupFile.VERSION + ").");
		}
		if (file.data() == null) {
			throw new InvalidRequestException("The backup has no data section.");
		}
		Data d = file.data();
		List<CategoryResponse> categories = nz(d.categories());
		List<AccountResponse> accounts = nz(d.accounts());
		List<TransactionResponse> transactions = nz(d.transactions());
		List<TransferResponse> transfers = nz(d.transfers());
		List<BudgetResponse> budgets = nz(d.budgets());
		List<RecurringResponse> recurring = nz(d.recurring());
		List<BillResponse> bills = nz(d.bills());
		List<GoalResponse> goals = nz(d.goals());
		List<ContributionResponse> contributions = nz(d.contributions());
		long total = (long) categories.size() + accounts.size() + transactions.size() + transfers.size()
				+ budgets.size() + recurring.size() + bills.size() + goals.size() + contributions.size();
		if (total > MAX_RECORDS) {
			throw new InvalidRequestException("The backup has more than " + MAX_RECORDS + " records.");
		}

		Problems problems = new Problems();
		Instant now = Instant.now();

		Map<String, String> categoryIds = assignIds("categories", categories, CategoryResponse::id, problems);
		Map<String, String> accountIds = assignIds("accounts", accounts, AccountResponse::id, problems);
		Map<String, String> recurringIds = assignIds("recurring", recurring, RecurringResponse::id, problems);
		Map<String, String> billIds = assignIds("bills", bills, BillResponse::id, problems);
		Map<String, String> goalIds = assignIds("goals", goals, GoalResponse::id, problems);
		assignIds("transactions", transactions, TransactionResponse::id, problems);
		assignIds("transfers", transfers, TransferResponse::id, problems);
		assignIds("budgets", budgets, BudgetResponse::id, problems);
		assignIds("contributions", contributions, ContributionResponse::id, problems);

		Map<String, TransactionType> categoryTypes = new HashMap<>();
		List<Category> categoryDocs = new ArrayList<>();
		Set<String> categoryNames = new HashSet<>();
		for (CategoryResponse c : categories) {
			String where = "categories \"" + c.id() + "\"";
			String name = text(c.name());
			problems.check(!name.isEmpty() && name.length() <= 50, where + ": name is required (max 50 characters)");
			problems.check(c.type() != null, where + ": type is required");
			problems.check(c.color() == null || COLOR.matcher(c.color()).matches(), where + ": invalid color");
			problems.check(c.type() == null || categoryNames.add(c.type() + ":" + name.toLowerCase(Locale.ROOT)),
					where + ": duplicate category name");
			if (c.id() != null && c.type() != null) {
				categoryTypes.put(c.id(), c.type());
			}
			Category doc = new Category();
			doc.setId(categoryIds.get(c.id()));
			doc.setUserId(userId);
			doc.setName(name);
			doc.setType(c.type());
			doc.setColor(c.color() == null ? "#94a3b8" : c.color());
			doc.setCreatedAt(orNow(c.createdAt(), now));
			doc.setUpdatedAt(orNow(c.updatedAt(), now));
			categoryDocs.add(doc);
		}

		List<Account> accountDocs = new ArrayList<>();
		Set<String> accountNames = new HashSet<>();
		for (AccountResponse a : accounts) {
			String where = "accounts \"" + a.id() + "\"";
			String name = text(a.name());
			problems.check(!name.isEmpty() && name.length() <= 50, where + ": name is required (max 50 characters)");
			problems.check(accountNames.add(name.toLowerCase(Locale.ROOT)), where + ": duplicate account name");
			problems.check(a.type() != null, where + ": type is required");
			problems.check(a.openingBalance() != null && a.openingBalance().signum() >= 0, where
					+ ": opening balance must be 0 or more");
			problems.check(a.currency() == null || "INR".equals(a.currency()), where + ": unsupported currency");
			problems.check(a.description() == null || a.description().length() <= 200, where
					+ ": description is too long");
			Account doc = new Account();
			doc.setId(accountIds.get(a.id()));
			doc.setUserId(userId);
			doc.setName(name);
			doc.setType(a.type() == null ? AccountType.BANK : a.type());
			doc.setOpeningBalance(a.openingBalance() == null ? BigDecimal.ZERO : a.openingBalance());
			doc.setCurrency("INR");
			doc.setDescription(text(a.description()));
			doc.setActive(a.isActive());
			doc.setCreatedAt(orNow(a.createdAt(), now));
			doc.setUpdatedAt(orNow(a.updatedAt(), now));
			accountDocs.add(doc);
		}

		List<Transaction> transactionDocs = new ArrayList<>();
		Set<String> sourceKeys = new HashSet<>();
		for (TransactionResponse t : transactions) {
			String where = "transactions \"" + t.id() + "\"";
			String title = text(t.title());
			problems.check(!title.isEmpty() && title.length() <= 100, where + ": title is required (max 100 characters)");
			problems.check(t.amount() != null && t.amount().signum() > 0, where + ": amount must be greater than zero");
			problems.check(t.type() != null, where + ": type is required");
			problems.check(t.date() != null, where + ": date is required");
			problems.check(accountIds.containsKey(t.accountId()), where + ": refers to a missing account");
			problems.check(categoryIds.containsKey(t.categoryId()), where + ": refers to a missing category");
			problems.check(t.type() == null || !categoryTypes.containsKey(t.categoryId())
					|| categoryTypes.get(t.categoryId()) == t.type(), where + ": category does not match the type");
			String key = remapKey(t.sourceKey(), recurringIds, billIds);
			problems.check(key == null || sourceKeys.add(key), where + ": duplicate source key");
			Transaction doc = new Transaction();
			doc.setUserId(userId);
			doc.setTitle(title);
			doc.setAmount(t.amount());
			doc.setType(t.type());
			doc.setCategoryId(categoryIds.get(t.categoryId()));
			doc.setAccountId(accountIds.get(t.accountId()));
			doc.setDate(t.date());
			doc.setDescription(text(t.description()));
			doc.setStatus(t.status() == null ? TransactionStatus.COMPLETED : t.status());
			doc.setSourceKey(key);
			doc.setCreatedAt(orNow(t.createdAt(), now));
			doc.setUpdatedAt(orNow(t.updatedAt(), now));
			doc.setId(newId());
			transactionDocs.add(doc);
		}

		List<Transfer> transferDocs = new ArrayList<>();
		for (TransferResponse t : transfers) {
			String where = "transfers \"" + t.id() + "\"";
			problems.check(accountIds.containsKey(t.fromAccountId()) && accountIds.containsKey(t.toAccountId()),
					where + ": refers to a missing account");
			problems.check(t.fromAccountId() == null || !t.fromAccountId().equals(t.toAccountId()), where
					+ ": source and destination must be different");
			problems.check(t.amount() != null && t.amount().signum() > 0, where + ": amount must be greater than zero");
			problems.check(t.date() != null, where + ": date is required");
			problems.check(t.description() == null || t.description().length() <= 200, where
					+ ": description is too long");
			Transfer doc = new Transfer();
			doc.setId(newId());
			doc.setUserId(userId);
			doc.setFromAccountId(accountIds.get(t.fromAccountId()));
			doc.setToAccountId(accountIds.get(t.toAccountId()));
			doc.setAmount(t.amount());
			doc.setDate(t.date());
			doc.setDescription(text(t.description()));
			doc.setCreatedAt(orNow(t.createdAt(), now));
			doc.setUpdatedAt(orNow(t.updatedAt(), now));
			transferDocs.add(doc);
		}

		List<Budget> budgetDocs = new ArrayList<>();
		for (BudgetResponse b : budgets) {
			String where = "budgets \"" + b.id() + "\"";
			String name = text(b.name());
			problems.check(!name.isEmpty() && name.length() <= 60, where + ": name is required (max 60 characters)");
			problems.check(categoryIds.containsKey(b.categoryId()), where + ": refers to a missing category");
			problems.check(categoryTypes.get(b.categoryId()) != TransactionType.INCOME, where
					+ ": needs an expense category");
			problems.check(b.amount() != null && b.amount().signum() > 0, where + ": amount must be greater than zero");
			problems.check(b.period() != null, where + ": period is required");
			Budget doc = new Budget();
			doc.setId(newId());
			doc.setUserId(userId);
			doc.setName(name);
			doc.setCategoryId(categoryIds.get(b.categoryId()));
			doc.setAmount(b.amount());
			doc.setPeriod(b.period());
			doc.setAlertThreshold(b.alertThreshold() >= 1 && b.alertThreshold() <= 100 ? b.alertThreshold() : 75);
			applyBudgetRange(doc, b, where, problems);
			doc.setCreatedAt(orNow(b.createdAt(), now));
			doc.setUpdatedAt(orNow(b.updatedAt(), now));
			budgetDocs.add(doc);
		}

		List<Recurring> recurringDocs = new ArrayList<>();
		for (RecurringResponse r : recurring) {
			String where = "recurring \"" + r.id() + "\"";
			String title = text(r.title());
			problems.check(!title.isEmpty() && title.length() <= 100, where + ": title is required (max 100 characters)");
			problems.check(r.amount() != null && r.amount().signum() > 0, where + ": amount must be greater than zero");
			problems.check(r.type() != null, where + ": type is required");
			problems.check(r.frequency() != null, where + ": frequency is required");
			problems.check(r.startDate() != null, where + ": start date is required");
			problems.check(r.endDate() == null || r.startDate() == null || !r.endDate().isBefore(r.startDate()), where
					+ ": end date must be on or after the start date");
			problems.check(accountIds.containsKey(r.accountId()), where + ": refers to a missing account");
			problems.check(categoryIds.containsKey(r.categoryId()), where + ": refers to a missing category");
			problems.check(r.type() == null || !categoryTypes.containsKey(r.categoryId())
					|| categoryTypes.get(r.categoryId()) == r.type(), where + ": category does not match the type");
			Recurring doc = new Recurring();
			doc.setId(recurringIds.get(r.id()));
			doc.setUserId(userId);
			doc.setTitle(title);
			doc.setDescription(text(r.description()));
			doc.setAmount(r.amount());
			doc.setType(r.type());
			doc.setCategoryId(categoryIds.get(r.categoryId()));
			doc.setAccountId(accountIds.get(r.accountId()));
			doc.setFrequency(r.frequency());
			doc.setStartDate(r.startDate());
			doc.setEndDate(r.endDate());
			doc.setLastGeneratedDate(r.lastGeneratedDate());
			if (r.status() != null) {
				doc.setStatus(r.status());
				doc.setNextDueDate(r.nextDueDate());
			} else if (r.frequency() != null && r.startDate() != null) {
				var schedule = RecurrenceCalculator.computeSchedule(r.startDate(), r.endDate(), r.frequency(),
						r.lastGeneratedDate());
				doc.setStatus(schedule.status());
				doc.setNextDueDate(schedule.nextDueDate());
			}
			doc.setCreatedAt(orNow(r.createdAt(), now));
			doc.setUpdatedAt(orNow(r.updatedAt(), now));
			recurringDocs.add(doc);
		}

		List<Bill> billDocs = new ArrayList<>();
		for (BillResponse b : bills) {
			String where = "bills \"" + b.id() + "\"";
			String name = text(b.name());
			problems.check(!name.isEmpty() && name.length() <= 80, where + ": name is required (max 80 characters)");
			problems.check(b.amount() != null && b.amount().signum() > 0, where + ": amount must be greater than zero");
			problems.check(b.dueDate() != null, where + ": due date is required");
			problems.check(b.frequency() != null, where + ": frequency is required");
			problems.check(b.notes() == null || b.notes().length() <= 250, where + ": notes are too long");
			problems.check(accountIds.containsKey(b.accountId()), where + ": refers to a missing account");
			problems.check(categoryIds.containsKey(b.categoryId()), where + ": refers to a missing category");
			problems.check(categoryTypes.get(b.categoryId()) != TransactionType.INCOME, where
					+ ": needs an expense category");
			Bill doc = new Bill();
			doc.setId(billIds.get(b.id()));
			doc.setUserId(userId);
			doc.setName(name);
			doc.setAmount(b.amount());
			doc.setCategoryId(categoryIds.get(b.categoryId()));
			doc.setAccountId(accountIds.get(b.accountId()));
			doc.setDueDate(b.dueDate());
			doc.setStartDate(b.startDate() == null ? b.dueDate() : b.startDate());
			doc.setFrequency(b.frequency());
			doc.setNotes(text(b.notes()));
			doc.setStatus(b.status() == null ? BillPaymentState.PENDING : b.status());
			doc.setPaidDate(b.paidDate());
			doc.setCreatedAt(orNow(b.createdAt(), now));
			doc.setUpdatedAt(orNow(b.updatedAt(), now));
			billDocs.add(doc);
		}

		List<Goal> goalDocs = new ArrayList<>();
		for (GoalResponse g : goals) {
			String where = "goals \"" + g.id() + "\"";
			String name = text(g.name());
			problems.check(!name.isEmpty() && name.length() <= 60, where + ": name is required (max 60 characters)");
			problems.check(g.description() == null || g.description().length() <= 250, where
					+ ": description is too long");
			problems.check(g.targetAmount() != null && g.targetAmount().signum() > 0, where
					+ ": target amount must be greater than zero");
			problems.check(g.targetDate() != null, where + ": target date is required");
			problems.check(g.category() != null && g.priority() != null, where + ": category and priority are required");
			problems.check(g.accountId() == null || g.accountId().isBlank() || accountIds.containsKey(g.accountId()),
					where + ": refers to a missing account");
			Goal doc = new Goal();
			doc.setId(goalIds.get(g.id()));
			doc.setUserId(userId);
			doc.setName(name);
			doc.setDescription(text(g.description()));
			doc.setTargetAmount(g.targetAmount());
			doc.setTargetDate(g.targetDate());
			doc.setCategory(g.category());
			doc.setPriority(g.priority());
			doc.setStatus(g.status() == null ? GoalStatus.ACTIVE : g.status());
			doc.setAccountId(g.accountId() == null || g.accountId().isBlank() ? null : accountIds.get(g.accountId()));
			doc.setCompletedDate(g.completedDate());
			doc.setCreatedAt(orNow(g.createdAt(), now));
			doc.setUpdatedAt(orNow(g.updatedAt(), now));
			goalDocs.add(doc);
		}

		List<GoalContribution> contributionDocs = new ArrayList<>();
		Set<String> requestIds = new HashSet<>();
		for (ContributionResponse c : contributions) {
			String where = "contributions \"" + c.id() + "\"";
			problems.check(goalIds.containsKey(c.goalId()), where + ": refers to a missing goal");
			problems.check(c.type() != null, where + ": type is required");
			problems.check(c.amount() != null && c.amount().signum() > 0, where + ": amount must be greater than zero");
			problems.check(c.date() != null, where + ": date is required");
			problems.check(c.notes() == null || c.notes().length() <= 200, where + ": notes are too long");
			problems.check(c.accountId() == null || c.accountId().isBlank() || accountIds.containsKey(c.accountId()),
					where + ": refers to a missing account");
			String requestId = remapRequestId(c.requestId(), goalIds);
			problems.check(requestId == null || requestIds.add(requestId), where + ": duplicate request id");
			GoalContribution doc = new GoalContribution();
			doc.setId(newId());
			doc.setUserId(userId);
			doc.setGoalId(goalIds.get(c.goalId()));
			doc.setType(c.type());
			doc.setAmount(c.amount());
			doc.setDate(c.date());
			doc.setAccountId(c.accountId() == null || c.accountId().isBlank() ? null : accountIds.get(c.accountId()));
			doc.setNotes(text(c.notes()));
			doc.setRequestId(requestId);
			doc.setCreatedAt(orNow(c.createdAt(), now));
			doc.setUpdatedAt(orNow(c.updatedAt(), now));
			contributionDocs.add(doc);
		}

		problems.throwIfAny();
		return new Plan(categoryDocs, accountDocs, transactionDocs, transferDocs, budgetDocs, recurringDocs, billDocs,
				goalDocs, contributionDocs);
	}

	private static void applyBudgetRange(Budget doc, BudgetResponse b, String where, Problems problems) {
		if (b.period() == null) {
			return;
		}
		switch (b.period()) {
			case MONTHLY -> {
				boolean ok = b.month() != null && b.month() >= 1 && b.month() <= 12 && b.year() != null
						&& b.year() >= 2000 && b.year() <= 2100;
				problems.check(ok, where + ": month and year are required");
				if (ok) {
					YearMonth month = YearMonth.of(b.year(), b.month());
					doc.setMonth(b.month());
					doc.setYear(b.year());
					doc.setStartDate(month.atDay(1));
					doc.setEndDate(month.atEndOfMonth());
				}
			}
			case YEARLY -> {
				boolean ok = b.year() != null && b.year() >= 2000 && b.year() <= 2100;
				problems.check(ok, where + ": year is required");
				if (ok) {
					doc.setYear(b.year());
					doc.setStartDate(LocalDate.of(b.year(), 1, 1));
					doc.setEndDate(LocalDate.of(b.year(), 12, 31));
				}
			}
		}
	}

	private static String remapKey(String key, Map<String, String> recurringIds, Map<String, String> billIds) {
		if (key == null || key.isBlank()) {
			return null;
		}
		String remapped = remapPrefixed(key, "recurring:", recurringIds);
		if (remapped == null) {
			remapped = remapPrefixed(key, "bill:", billIds);
		}
		return remapped != null ? remapped : key;
	}

	/** "<prefix><oldId>:<rest>" -> "<prefix><newId>:<rest>", or null when the key has another shape. */
	private static String remapPrefixed(String key, String prefix, Map<String, String> ids) {
		if (!key.startsWith(prefix)) {
			return null;
		}
		String rest = key.substring(prefix.length());
		int colon = rest.indexOf(':');
		if (colon <= 0 || !ids.containsKey(rest.substring(0, colon))) {
			return null;
		}
		return prefix + ids.get(rest.substring(0, colon)) + rest.substring(colon);
	}

	private static String remapRequestId(String requestId, Map<String, String> goalIds) {
		if (requestId == null || requestId.isBlank()) {
			return null;
		}
		if (requestId.startsWith("initial:") && goalIds.containsKey(requestId.substring("initial:".length()))) {
			return "initial:" + goalIds.get(requestId.substring("initial:".length()));
		}
		return requestId;
	}

	private static <T> Map<String, String> assignIds(String collection, List<T> items, Function<T, String> idOf,
			Problems problems) {
		Map<String, String> ids = new HashMap<>();
		for (T item : items) {
			String id = idOf.apply(item);
			if (id == null || id.isBlank()) {
				problems.add(collection + ": a record has no id");
			} else if (ids.putIfAbsent(id, newId()) != null) {
				problems.add(collection + ": duplicate id \"" + id + "\"");
			}
		}
		return ids;
	}

	private static String newId() {
		return new ObjectId().toHexString();
	}

	private static String text(String value) {
		return value == null ? "" : value.trim();
	}

	private static Instant orNow(Instant value, Instant now) {
		return value == null ? now : value;
	}

	private static <T> List<T> nz(List<T> list) {
		return list == null ? List.of() : list;
	}

	private static final class Problems {

		private final List<String> messages = new ArrayList<>();
		private int count;

		void check(boolean ok, String message) {
			if (!ok) {
				add(message);
			}
		}

		void add(String message) {
			count++;
			if (messages.size() < MAX_REPORTED_ERRORS) {
				messages.add(message);
			}
		}

		void throwIfAny() {
			if (count > 0) {
				String more = count > messages.size() ? " (and " + (count - messages.size()) + " more)" : "";
				throw new InvalidRequestException("Invalid backup: " + String.join("; ", messages) + more);
			}
		}
	}
}
