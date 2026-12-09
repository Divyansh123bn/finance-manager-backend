package com.financemanager;

import com.financemanager.account.Account;
import com.financemanager.account.AccountRepository;
import com.financemanager.bill.Bill;
import com.financemanager.bill.BillPaymentState;
import com.financemanager.bill.BillRepository;
import com.financemanager.budget.Budget;
import com.financemanager.budget.BudgetRepository;
import com.financemanager.category.Category;
import com.financemanager.category.CategoryRepository;
import com.financemanager.goal.Goal;
import com.financemanager.goal.GoalContribution;
import com.financemanager.goal.GoalContributionRepository;
import com.financemanager.goal.GoalRepository;
import com.financemanager.recurring.Recurring;
import com.financemanager.recurring.RecurringRepository;
import com.financemanager.recurring.RecurringStatus;
import com.financemanager.settings.UserSettings;
import com.financemanager.settings.UserSettingsRepository;
import com.financemanager.transaction.Transaction;
import com.financemanager.transaction.TransactionFilter;
import com.financemanager.transaction.TransactionRepository;
import com.financemanager.transaction.TransactionType;
import com.financemanager.transfer.Transfer;
import com.financemanager.transfer.TransferRepository;
import com.financemanager.user.User;
import com.financemanager.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Full Spring context (security filter chain, JWT, validation, exception handling) with the Mongo repositories
 * replaced by in-memory stubs, so no database is needed. The clock is fixed at {@link TestClockConfig#TODAY}.
 */
@SpringBootTest(properties = {
		"spring.mongodb.uri=mongodb://localhost:27017/finance_manager_test?serverSelectionTimeoutMS=300",
		"spring.data.mongodb.auto-index-creation=false",
		"app.recurring.scheduler.enabled=false",
		"app.jwt.secret=test-secret-test-secret-test-secret-123456"
})
@AutoConfigureMockMvc
@Import(TestClockConfig.class)
public abstract class AbstractApiTest {

	@Autowired
	protected MockMvc mockMvc;
	@Autowired
	protected MutableClock clock;

	@MockitoBean
	protected UserRepository userRepository;
	@MockitoBean
	protected AccountRepository accountRepository;
	@MockitoBean
	protected TransactionRepository transactionRepository;
	@MockitoBean
	protected BudgetRepository budgetRepository;
	@MockitoBean
	protected RecurringRepository recurringRepository;
	@MockitoBean
	protected BillRepository billRepository;
	@MockitoBean
	protected GoalRepository goalRepository;
	@MockitoBean
	protected GoalContributionRepository contributionRepository;
	@MockitoBean
	protected CategoryRepository categoryRepository;
	@MockitoBean
	protected TransferRepository transferRepository;
	@MockitoBean
	protected UserSettingsRepository settingsRepository;

	protected final Map<String, User> users = new LinkedHashMap<>();
	protected final Map<String, Account> accounts = new LinkedHashMap<>();
	protected final Map<String, Transaction> transactions = new LinkedHashMap<>();
	protected final Map<String, Budget> budgets = new LinkedHashMap<>();
	protected final Map<String, Recurring> recurring = new LinkedHashMap<>();
	protected final Map<String, Bill> bills = new LinkedHashMap<>();
	protected final Map<String, Goal> goals = new LinkedHashMap<>();
	protected final Map<String, GoalContribution> entries = new LinkedHashMap<>();
	protected final Map<String, Category> categories = new LinkedHashMap<>();
	protected final Map<String, Transfer> transfers = new LinkedHashMap<>();
	protected final Map<String, UserSettings> settingsDocs = new LinkedHashMap<>();

	@BeforeEach
	void stubRepositories() {
		clock.setDate(TestClockConfig.TODAY);
		List.of(users, accounts, transactions, budgets, recurring, bills, goals, entries).forEach(Map::clear);

		stubCrud(userRepository, users, User.class, User::getId, User::setId);
		when(userRepository.existsByEmail(anyString()))
				.thenAnswer(inv -> users.values().stream().anyMatch(u -> u.getEmail().equals(inv.getArgument(0))));
		when(userRepository.findByEmail(anyString())).thenAnswer(inv -> users.values().stream()
				.filter(u -> u.getEmail().equals(inv.getArgument(0))).findFirst());

		stubCrud(accountRepository, accounts, Account.class, Account::getId, Account::setId);
		when(accountRepository.findByUserId(anyString())).thenAnswer(inv -> accounts.values().stream()
				.filter(a -> a.getUserId().equals(inv.getArgument(0))).toList());
		when(accountRepository.findByIdAndUserId(anyString(), anyString())).thenAnswer(inv -> Optional
				.ofNullable(accounts.get(inv.<String>getArgument(0)))
				.filter(a -> a.getUserId().equals(inv.getArgument(1))));
		when(accountRepository.findByUserIdAndNameIgnoreCase(anyString(), anyString()))
				.thenAnswer(inv -> accounts.values().stream()
						.filter(a -> a.getUserId().equals(inv.getArgument(0))
								&& a.getName().equalsIgnoreCase(inv.getArgument(1)))
						.findFirst());

		stubCrud(transactionRepository, transactions, Transaction.class, Transaction::getId, Transaction::setId);
		when(transactionRepository.findByIdAndUserId(anyString(), anyString())).thenAnswer(inv -> Optional
				.ofNullable(transactions.get(inv.<String>getArgument(0)))
				.filter(t -> t.getUserId().equals(inv.getArgument(1))));
		when(transactionRepository.existsByUserIdAndAccountId(anyString(), anyString()))
				.thenAnswer(inv -> transactions.values().stream().anyMatch(t -> t.getUserId().equals(inv.getArgument(0))
						&& t.getAccountId().equals(inv.getArgument(1))));
		when(transactionRepository.existsByUserIdAndSourceKey(anyString(), anyString()))
				.thenAnswer(inv -> transactions.values().stream().anyMatch(t -> t.getUserId().equals(inv.getArgument(0))
						&& inv.getArgument(1).equals(t.getSourceKey())));
		when(transactionRepository.findByUserIdAndSourceKeyStartingWith(anyString(), anyString()))
				.thenAnswer(inv -> transactions.values().stream().filter(t -> t.getUserId().equals(inv.getArgument(0))
						&& t.getSourceKey() != null && t.getSourceKey().startsWith(inv.<String>getArgument(1))).toList());
		when(transactionRepository.search(anyString(), any(TransactionFilter.class))).thenAnswer(inv -> {
			String userId = inv.getArgument(0);
			TransactionFilter f = inv.getArgument(1);
			List<Transaction> result = new ArrayList<>(transactions.values().stream()
					.filter(t -> t.getUserId().equals(userId))
					.filter(t -> f.type() == null || t.getType() == f.type())
					.filter(t -> f.accountId() == null || t.getAccountId().equals(f.accountId()))
					.filter(t -> f.categoryId() == null || t.getCategoryId().equals(f.categoryId()))
					.filter(t -> f.dateFrom() == null || !t.getDate().isBefore(f.dateFrom()))
					.filter(t -> f.dateTo() == null || !t.getDate().isAfter(f.dateTo()))
					.toList());
			result.sort(Comparator.comparing(Transaction::getDate).reversed());
			return result;
		});

		stubCrud(budgetRepository, budgets, Budget.class, Budget::getId, Budget::setId);
		when(budgetRepository.findByUserId(anyString())).thenAnswer(inv -> budgets.values().stream()
				.filter(b -> b.getUserId().equals(inv.getArgument(0))).toList());
		when(budgetRepository.findByIdAndUserId(anyString(), anyString())).thenAnswer(inv -> Optional
				.ofNullable(budgets.get(inv.<String>getArgument(0))).filter(b -> b.getUserId().equals(inv.getArgument(1))));

		stubCrud(recurringRepository, recurring, Recurring.class, Recurring::getId, Recurring::setId);
		when(recurringRepository.findByUserId(anyString())).thenAnswer(inv -> recurring.values().stream()
				.filter(r -> r.getUserId().equals(inv.getArgument(0))).toList());
		when(recurringRepository.findByIdAndUserId(anyString(), anyString())).thenAnswer(inv -> Optional
				.ofNullable(recurring.get(inv.<String>getArgument(0))).filter(r -> r.getUserId().equals(inv.getArgument(1))));
		when(recurringRepository.findByUserIdAndStatusAndNextDueDateLessThanEqual(anyString(),
				any(RecurringStatus.class), any(LocalDate.class))).thenAnswer(inv -> recurring.values().stream()
				.filter(r -> r.getUserId().equals(inv.getArgument(0)) && dueBy(r, inv.getArgument(1), inv.getArgument(2)))
				.toList());
		when(recurringRepository.findByStatusAndNextDueDateLessThanEqual(any(RecurringStatus.class), any(LocalDate.class)))
				.thenAnswer(inv -> recurring.values().stream()
						.filter(r -> dueBy(r, inv.getArgument(0), inv.getArgument(1))).toList());

		stubCrud(billRepository, bills, Bill.class, Bill::getId, Bill::setId);
		when(billRepository.findByUserId(anyString())).thenAnswer(inv -> bills.values().stream()
				.filter(b -> b.getUserId().equals(inv.getArgument(0))).toList());
		when(billRepository.findByIdAndUserId(anyString(), anyString())).thenAnswer(inv -> Optional
				.ofNullable(bills.get(inv.<String>getArgument(0))).filter(b -> b.getUserId().equals(inv.getArgument(1))));

		stubCrud(goalRepository, goals, Goal.class, Goal::getId, Goal::setId);
		when(goalRepository.findByUserId(anyString())).thenAnswer(inv -> goals.values().stream()
				.filter(g -> g.getUserId().equals(inv.getArgument(0))).toList());
		when(goalRepository.findByIdAndUserId(anyString(), anyString())).thenAnswer(inv -> Optional
				.ofNullable(goals.get(inv.<String>getArgument(0))).filter(g -> g.getUserId().equals(inv.getArgument(1))));

		stubCrud(contributionRepository, entries, GoalContribution.class, GoalContribution::getId,
				GoalContribution::setId);
		when(contributionRepository.findByUserId(anyString())).thenAnswer(inv -> entries.values().stream()
				.filter(e -> e.getUserId().equals(inv.getArgument(0))).toList());
		when(contributionRepository.findByUserIdAndGoalId(anyString(), anyString())).thenAnswer(inv -> entries.values()
				.stream().filter(e -> e.getUserId().equals(inv.getArgument(0)) && e.getGoalId().equals(inv.getArgument(1)))
				.toList());
		when(contributionRepository.findByUserIdAndAccountId(anyString(), anyString())).thenAnswer(inv -> entries
				.values().stream().filter(e -> e.getUserId().equals(inv.getArgument(0))
						&& inv.getArgument(1).equals(e.getAccountId())).toList());
		when(contributionRepository.findByIdAndUserIdAndGoalId(anyString(), anyString(), anyString()))
				.thenAnswer(inv -> Optional.ofNullable(entries.get(inv.<String>getArgument(0)))
						.filter(e -> e.getUserId().equals(inv.getArgument(1)) && e.getGoalId().equals(inv.getArgument(2))));
		when(contributionRepository.existsByUserIdAndAccountId(anyString(), anyString())).thenAnswer(inv -> entries
				.values().stream().anyMatch(e -> e.getUserId().equals(inv.getArgument(0))
						&& inv.getArgument(1).equals(e.getAccountId())));
		when(contributionRepository.existsByUserIdAndRequestId(anyString(), anyString())).thenAnswer(inv -> entries
				.values().stream().anyMatch(e -> e.getUserId().equals(inv.getArgument(0))
						&& inv.getArgument(1).equals(e.getRequestId())));
	}

	/** Stubs for categories, transfers, settings and the bulk/exists methods used by data import and category rules. */
	@BeforeEach
	void stubModuleRepositories() {
		List.of(categories, transfers, settingsDocs).forEach(Map::clear);

		when(userRepository.findById(anyString())).thenAnswer(inv -> Optional.ofNullable(users.get(inv.<String>getArgument(0))));

		stubCrud(categoryRepository, categories, Category.class, Category::getId, Category::setId);
		when(categoryRepository.findByUserId(anyString())).thenAnswer(inv -> categories.values().stream()
				.filter(c -> c.getUserId().equals(inv.getArgument(0))).toList());
		// Ids such as "cat-food" used throughout the older tests resolve to a ready-made category of the user.
		when(categoryRepository.findByIdAndUserId(anyString(), anyString())).thenAnswer(inv -> {
			String id = inv.getArgument(0);
			String userId = inv.getArgument(1);
			Category stored = categories.get(id);
			if (stored != null) {
				return Optional.of(stored).filter(c -> c.getUserId().equals(userId));
			}
			if (id.startsWith("cat-")) {
				Category legacy = new Category();
				legacy.setId(id);
				legacy.setUserId(userId);
				legacy.setName(id);
				legacy.setType(id.equals("cat-salary") || id.equals("cat-freelance") ? TransactionType.INCOME
						: TransactionType.EXPENSE);
				return Optional.of(legacy);
			}
			return Optional.empty();
		});

		stubCrud(transferRepository, transfers, Transfer.class, Transfer::getId, Transfer::setId);
		when(transferRepository.findByUserId(anyString())).thenAnswer(inv -> transfers.values().stream()
				.filter(t -> t.getUserId().equals(inv.getArgument(0))).toList());
		when(transferRepository.findByIdAndUserId(anyString(), anyString())).thenAnswer(inv -> Optional
				.ofNullable(transfers.get(inv.<String>getArgument(0))).filter(t -> t.getUserId().equals(inv.getArgument(1))));
		when(transferRepository.existsByUserIdAndFromAccountId(anyString(), anyString())).thenAnswer(inv -> transfers
				.values().stream().anyMatch(t -> t.getUserId().equals(inv.getArgument(0))
						&& t.getFromAccountId().equals(inv.getArgument(1))));
		when(transferRepository.existsByUserIdAndToAccountId(anyString(), anyString())).thenAnswer(inv -> transfers
				.values().stream().anyMatch(t -> t.getUserId().equals(inv.getArgument(0))
						&& t.getToAccountId().equals(inv.getArgument(1))));

		stubCrud(settingsRepository, settingsDocs, UserSettings.class, UserSettings::getId, UserSettings::setId);
		when(settingsRepository.findByUserId(anyString())).thenAnswer(inv -> settingsDocs.values().stream()
				.filter(s -> s.getUserId().equals(inv.getArgument(0))).findFirst());

		when(transactionRepository.existsByUserIdAndCategoryId(anyString(), anyString())).thenAnswer(inv -> transactions
				.values().stream().anyMatch(t -> t.getUserId().equals(inv.getArgument(0))
						&& t.getCategoryId().equals(inv.getArgument(1))));
		when(budgetRepository.existsByUserIdAndCategoryId(anyString(), anyString())).thenAnswer(inv -> budgets
				.values().stream().anyMatch(b -> b.getUserId().equals(inv.getArgument(0))
						&& b.getCategoryId().equals(inv.getArgument(1))));
		when(recurringRepository.existsByUserIdAndCategoryId(anyString(), anyString())).thenAnswer(inv -> recurring
				.values().stream().anyMatch(r -> r.getUserId().equals(inv.getArgument(0))
						&& r.getCategoryId().equals(inv.getArgument(1))));
		when(billRepository.existsByUserIdAndCategoryId(anyString(), anyString())).thenAnswer(inv -> bills
				.values().stream().anyMatch(b -> b.getUserId().equals(inv.getArgument(0))
						&& b.getCategoryId().equals(inv.getArgument(1))));

		doAnswer(inv -> {
			entries.values().removeIf(e -> e.getUserId().equals(inv.getArgument(0)) && e.getGoalId().equals(inv.getArgument(1)));
			return null;
		}).when(contributionRepository).deleteByUserIdAndGoalId(anyString(), anyString());
		when(billRepository.applyPayment(anyString(), anyString(), any(LocalDate.class), any(), any())).thenAnswer(inv -> {
			Bill bill = bills.get(inv.<String>getArgument(0));
			LocalDate paidDueDate = inv.getArgument(2);
			LocalDate newDueDate = inv.getArgument(3);
			if (bill == null || !bill.getUserId().equals(inv.getArgument(1)) || bill.getStatus() != BillPaymentState.PENDING
					|| !bill.getDueDate().equals(paidDueDate)) {
				return false;
			}
			if (newDueDate != null) {
				bill.setDueDate(newDueDate);
			} else {
				bill.setStatus(BillPaymentState.PAID);
				bill.setPaidDate(inv.getArgument(4));
			}
			return true;
		});
		doAnswer(wipe(accounts, Account::getUserId)).when(accountRepository).deleteByUserId(anyString());
		doAnswer(wipe(transactions, Transaction::getUserId)).when(transactionRepository).deleteByUserId(anyString());
		doAnswer(wipe(transfers, Transfer::getUserId)).when(transferRepository).deleteByUserId(anyString());
		doAnswer(wipe(budgets, Budget::getUserId)).when(budgetRepository).deleteByUserId(anyString());
		doAnswer(wipe(recurring, Recurring::getUserId)).when(recurringRepository).deleteByUserId(anyString());
		doAnswer(wipe(bills, Bill::getUserId)).when(billRepository).deleteByUserId(anyString());
		doAnswer(wipe(goals, Goal::getUserId)).when(goalRepository).deleteByUserId(anyString());
		doAnswer(wipe(entries, GoalContribution::getUserId)).when(contributionRepository).deleteByUserId(anyString());
		doAnswer(wipe(categories, Category::getUserId)).when(categoryRepository).deleteByUserId(anyString());

		doAnswer(saveAll(accounts, Account::getId, Account::setId)).when(accountRepository).saveAll(anyIterable());
		doAnswer(saveAll(transactions, Transaction::getId, Transaction::setId)).when(transactionRepository)
				.saveAll(anyIterable());
		doAnswer(saveAll(transfers, Transfer::getId, Transfer::setId)).when(transferRepository).saveAll(anyIterable());
		doAnswer(saveAll(budgets, Budget::getId, Budget::setId)).when(budgetRepository).saveAll(anyIterable());
		doAnswer(saveAll(recurring, Recurring::getId, Recurring::setId)).when(recurringRepository)
				.saveAll(anyIterable());
		doAnswer(saveAll(bills, Bill::getId, Bill::setId)).when(billRepository).saveAll(anyIterable());
		doAnswer(saveAll(goals, Goal::getId, Goal::setId)).when(goalRepository).saveAll(anyIterable());
		doAnswer(saveAll(entries, GoalContribution::getId, GoalContribution::setId)).when(contributionRepository)
				.saveAll(anyIterable());
		doAnswer(saveAll(categories, Category::getId, Category::setId)).when(categoryRepository)
				.saveAll(anyIterable());
	}

	private static <T> Answer<Object> wipe(Map<String, T> store, Function<T, String> userOf) {
		return inv -> {
			store.values().removeIf(e -> userOf.apply(e).equals(inv.getArgument(0)));
			return null;
		};
	}

	protected static <T> Answer<Object> saveAll(Map<String, T> store, Function<T, String> getId,
			BiConsumer<T, String> setId) {
		return inv -> {
			List<T> saved = new ArrayList<>();
			for (Object o : inv.<Iterable<?>>getArgument(0)) {
				@SuppressWarnings("unchecked")
				T entity = (T) o;
				if (getId.apply(entity) == null) {
					setId.accept(entity, UUID.randomUUID().toString());
				}
				store.put(getId.apply(entity), entity);
				saved.add(entity);
			}
			return saved;
		};
	}

	private static boolean dueBy(Recurring r, RecurringStatus status, LocalDate date) {
		return r.getStatus() == status && r.getNextDueDate() != null && !r.getNextDueDate().isAfter(date);
	}

	/** save() assigns an id and stores the entity; delete() removes it. */
	private static <T> void stubCrud(MongoRepository<T, String> repo, Map<String, T> store, Class<T> type,
			Function<T, String> getId, BiConsumer<T, String> setId) {
		when(repo.save(any(type))).thenAnswer(inv -> {
			T entity = inv.getArgument(0);
			if (getId.apply(entity) == null) {
				setId.accept(entity, UUID.randomUUID().toString());
			}
			store.put(getId.apply(entity), entity);
			return entity;
		});
		doAnswer(inv -> store.remove(getId.apply(inv.getArgument(0)))).when(repo).delete(any(type));
	}

	protected String registerAndGetToken(String email) throws Exception {
		String body = "{\"name\":\"Test User\",\"email\":\"" + email + "\",\"password\":\"password123\"}";
		String response = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content(body)).andReturn().getResponse().getContentAsString();
		return JsonPath.read(response, "$.accessToken");
	}

	protected static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request, String token) {
		return request.header("Authorization", "Bearer " + token);
	}

	protected ResultActions send(MockHttpServletRequestBuilder request, String token, String json) throws Exception {
		MockHttpServletRequestBuilder builder = bearer(request, token);
		if (json != null) {
			builder.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return mockMvc.perform(builder);
	}

	protected static String idOf(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

	protected static String accountJson(String name) {
		return accountJson(name, "1000.50");
	}

	protected static String accountJson(String name, String openingBalance) {
		return "{\"name\":\"" + name + "\",\"type\":\"BANK\",\"openingBalance\":" + openingBalance
				+ ",\"currency\":\"INR\",\"description\":\"Main\",\"isActive\":true}";
	}

	protected static String transactionJson(String accountId, String type, String categoryId, String date) {
		return transactionJson(accountId, type, categoryId, date, "250.75");
	}

	protected static String transactionJson(String accountId, String type, String categoryId, String date, String amount) {
		return "{\"type\":\"" + type + "\",\"title\":\"Groceries\",\"amount\":" + amount + ",\"categoryId\":\""
				+ categoryId + "\",\"accountId\":\"" + accountId + "\",\"date\":\"" + date + "\","
				+ "\"description\":\"\"}";
	}

	protected String newAccount(String token, String name) throws Exception {
		return idOf(send(post("/api/accounts"), token, accountJson(name)));
	}

	protected String newAccount(String token, String name, String openingBalance) throws Exception {
		return idOf(send(post("/api/accounts"), token, accountJson(name, openingBalance)));
	}
}
