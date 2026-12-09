package com.financemanager.mongo;

import com.financemanager.account.AccountRepository;
import com.financemanager.bill.BillPaymentState;
import com.financemanager.bill.BillRepository;
import com.financemanager.budget.BudgetRepository;
import com.financemanager.category.CategoryRepository;
import com.financemanager.goal.ContributionType;
import com.financemanager.goal.GoalContribution;
import com.financemanager.goal.GoalContributionRepository;
import com.financemanager.goal.GoalRepository;
import com.financemanager.recurring.Frequency;
import com.financemanager.recurring.Recurring;
import com.financemanager.recurring.RecurringRepository;
import com.financemanager.recurring.RecurringService;
import com.financemanager.recurring.RecurringStatus;
import com.financemanager.settings.UserSettings;
import com.financemanager.settings.UserSettingsRepository;
import com.financemanager.transaction.Transaction;
import com.financemanager.transaction.TransactionFilter;
import com.financemanager.transaction.TransactionRepository;
import com.financemanager.transaction.TransactionType;
import com.financemanager.transfer.TransferRepository;
import com.jayway.jsonpath.JsonPath;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the real repositories, indexes and converters against a real MongoDB. NOT part of the normal build: it is
 * skipped unless MONGODB_TEST_URI is set, and it is not matched by the default surefire pattern. Run it with
 *
 *   MONGODB_TEST_URI=mongodb://localhost:27017 ./mvnw test -Dtest='*MongoIT'
 *
 * Everything happens in a throwaway database (fm_it_<random>) that is dropped at the end; no existing database is
 * touched. Use a local or disposable MongoDB, not production data.
 */
@EnabledIfEnvironmentVariable(named = PersistenceMongoIT.ENV, matches = ".+")
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PersistenceMongoIT {

	static final String ENV = "MONGODB_TEST_URI";
	private static final String DATABASE = "fm_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
	private static final ZoneId APP_ZONE = ZoneId.of("Asia/Kolkata");

	/**
	 * The URI may name no database or a test database (finance_manager_integration_test, fm_it_*). A URI naming any other
	 * database (for example the application's own) is refused before the Spring context, and with it any index creation,
	 * touches the server. The tests then always run in the random database below, never in a database named in the URI.
	 */
	static void requireTestUri(String uri) {
		Matcher matcher = Pattern.compile("^mongodb(\\+srv)?://[^/]*/([^?]*)").matcher(uri == null ? "" : uri);
		String database = matcher.find() ? matcher.group(2) : "";
		if (!database.isBlank() && !database.startsWith("fm_it_") && !database.startsWith("finance_manager_integration_test")) {
			throw new IllegalStateException(ENV + " names a database that is not a test database; use a URI without a database name "
					+ "or with finance_manager_integration_test. Refusing to run destructive tests.");
		}
	}

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		requireTestUri(System.getenv(ENV));
		registry.add("spring.mongodb.uri", () -> System.getenv(ENV));
		registry.add("spring.mongodb.database", () -> DATABASE);
		registry.add("spring.data.mongodb.auto-index-creation", () -> "true");
		registry.add("app.recurring.scheduler.enabled", () -> "false");
		registry.add("app.jwt.secret", () -> "integration-secret-integration-secret-123");
	}

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private MongoTemplate mongoTemplate;
	@Autowired
	private Clock clock;
	@Autowired
	private RecurringService recurringService;
	@Autowired
	private TransactionRepository transactionRepository;
	@Autowired
	private GoalContributionRepository contributionRepository;
	@Autowired
	private UserSettingsRepository settingsRepository;
	@Autowired
	private BillRepository billRepository;
	@Autowired
	private RecurringRepository recurringRepository;
	@Autowired
	private AccountRepository accountRepository;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private BudgetRepository budgetRepository;
	@Autowired
	private TransferRepository transferRepository;
	@Autowired
	private GoalRepository goalRepository;

	@BeforeAll
	void requireDisposableDatabase() {
		assertThat(mongoTemplate.getDb().getName()).as("database the tests run in").isEqualTo(DATABASE).startsWith("fm_it_");
	}

	@AfterAll
	void dropDatabase() {
		if (DATABASE.equals(mongoTemplate.getDb().getName())) {
			mongoTemplate.getDb().drop(); // only ever the throwaway database
		}
	}

	// ---- helpers -------------------------------------------------------------------------------------------

	private record Session(String token, String userId) {
	}

	private Session register() throws Exception {
		String body = "{\"name\":\"IT User\",\"email\":\"" + UUID.randomUUID() + "@example.com\",\"password\":\"password123\"}";
		String response = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return new Session(JsonPath.read(response, "$.accessToken"), JsonPath.read(response, "$.user.id"));
	}

	private ResultActions call(MockHttpServletRequestBuilder request, Session s, String json) throws Exception {
		request.header("Authorization", "Bearer " + s.token());
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return mockMvc.perform(request);
	}

	private String idOf(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

	private String categoryId(Session s, String name) throws Exception {
		String body = call(get("/api/categories"), s, null).andReturn().getResponse().getContentAsString();
		List<String> ids = JsonPath.read(body, "$[?(@.name=='" + name + "')].id");
		return ids.get(0);
	}

	private String account(Session s, String name, String opening) throws Exception {
		return idOf(call(post("/api/accounts"), s, "{\"name\":\"" + name + "\",\"type\":\"BANK\",\"openingBalance\":"
				+ opening + ",\"currency\":\"INR\",\"isActive\":true}").andExpect(status().isCreated()));
	}

	private LocalDate today() {
		return LocalDate.now(clock);
	}

	private String transactionJson(String account, String type, String category, LocalDate date, String amount) {
		return "{\"type\":\"" + type + "\",\"title\":\"T\",\"amount\":" + amount + ",\"categoryId\":\"" + category
				+ "\",\"accountId\":\"" + account + "\",\"date\":\"" + date + "\"}";
	}

	private <T> List<T> runConcurrently(int threads, Callable<T> task) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch go = new CountDownLatch(1);
		List<Future<T>> futures = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			futures.add(pool.submit(() -> {
				go.await();
				return task.call();
			}));
		}
		go.countDown();
		List<T> results = new ArrayList<>();
		for (Future<T> f : futures) {
			results.add(f.get());
		}
		pool.shutdown();
		return results;
	}

	// ---- indexes -------------------------------------------------------------------------------------------

	@Test
	void uniqueAndPartialIndexesExistOnTheRealDatabase() {
		List<IndexInfo> users = mongoTemplate.indexOps("users").getIndexInfo();
		assertThat(users).anySatisfy(i -> {
			assertThat(i.isUnique()).isTrue();
			assertThat(i.getIndexFields()).anyMatch(f -> f.getKey().equals("email"));
		});
		assertThat(mongoTemplate.indexOps("transactions").getIndexInfo()).anySatisfy(i -> {
			assertThat(i.getName()).isEqualTo("user_source_key");
			assertThat(i.isUnique()).isTrue();
			assertThat(i.getPartialFilterExpression()).isNotNull();
		});
		assertThat(mongoTemplate.indexOps("goal_contributions").getIndexInfo()).anySatisfy(i -> {
			assertThat(i.getName()).isEqualTo("user_request_id");
			assertThat(i.isUnique()).isTrue();
		});
		assertThat(mongoTemplate.indexOps("user_settings").getIndexInfo()).anySatisfy(i -> {
			assertThat(i.isUnique()).isTrue();
			assertThat(i.getIndexFields()).anyMatch(f -> f.getKey().equals("userId"));
		});
		// The indexes actually found on the server (names and options only), for the verification report.
		for (String collection : List.of("users", "transactions", "goal_contributions", "user_settings")) {
			for (IndexInfo i : mongoTemplate.indexOps(collection).getIndexInfo()) {
				System.out.println("INDEX " + collection + " name=" + i.getName() + " unique=" + i.isUnique() + " keys="
						+ i.getIndexFields().stream().map(f -> f.getKey()).toList() + " partial=" + i.getPartialFilterExpression());
			}
		}
	}

	@Test
	void documentsAreCreatedUpdatedAndDeletedWithExactMoneyAndDates() throws Exception {
		Session s = register();
		String acc = account(s, "CrudAccount", "100.10");
		ObjectId accKey = new ObjectId(acc);
		Document created = mongoTemplate.getCollection("accounts").find(new Document("_id", accKey)).first();
		assertThat(created).isNotNull();
		assertThat(created.getString("userId")).isEqualTo(s.userId());
		assertThat(((Decimal128) created.get("openingBalance")).bigDecimalValue()).isEqualByComparingTo("100.10");

		call(put("/api/accounts/" + acc), s, "{\"name\":\"CrudRenamed\",\"type\":\"BANK\",\"openingBalance\":250.55,"
				+ "\"currency\":\"INR\",\"isActive\":false}").andExpect(status().isOk());
		Document updated = mongoTemplate.getCollection("accounts").find(new Document("_id", accKey)).first();
		assertThat(updated.getString("name")).isEqualTo("CrudRenamed");
		assertThat(((Decimal128) updated.get("openingBalance")).bigDecimalValue()).isEqualByComparingTo("250.55");
		assertThat(updated.getBoolean("active")).isFalse();
		assertThat(updated.get("createdAt")).isEqualTo(created.get("createdAt"));
		call(put("/api/accounts/" + acc), s, "{\"name\":\"CrudRenamed\",\"type\":\"BANK\",\"openingBalance\":250.55,"
				+ "\"currency\":\"INR\",\"isActive\":true}").andExpect(status().isOk());

		String food = categoryId(s, "Food");
		String tx = idOf(call(post("/api/transactions"), s, transactionJson(acc, "EXPENSE", food, LocalDate.of(2026, 1, 31), "19.99"))
				.andExpect(status().isCreated()));
		call(put("/api/transactions/" + tx), s, transactionJson(acc, "EXPENSE", food, LocalDate.of(2026, 3, 1), "1234.56"))
				.andExpect(status().isOk());
		Document txDoc = mongoTemplate.getCollection("transactions").find(new Document("_id", new ObjectId(tx))).first();
		assertThat(((Decimal128) txDoc.get("amount")).bigDecimalValue()).isEqualByComparingTo("1234.56");
		assertThat(((Date) txDoc.get("date")).toInstant()).isEqualTo(LocalDate.of(2026, 3, 1).atStartOfDay(APP_ZONE).toInstant());
		call(get("/api/transactions/" + tx), s, null).andExpect(status().isOk());
		assertThat(transactionRepository.findById(tx).orElseThrow().getDate()).isEqualTo(LocalDate.of(2026, 3, 1));

		call(delete("/api/transactions/" + tx), s, null).andExpect(status().isNoContent());
		assertThat(mongoTemplate.getCollection("transactions").countDocuments(new Document("_id", new ObjectId(tx)))).isZero();
		call(delete("/api/accounts/" + acc), s, null).andExpect(status().isNoContent());
		assertThat(mongoTemplate.getCollection("accounts").countDocuments(new Document("_id", accKey))).isZero();
		call(get("/api/accounts/" + acc), s, null).andExpect(status().isNotFound());
	}

	@Test
	void uniqueIndexesRejectDuplicatesButIgnoreMissingKeys() {
		String user = "u-" + UUID.randomUUID();
		transactionRepository.save(transaction(user, "recurring:r1:2026-01-01"));
		assertThatThrownBy(() -> transactionRepository.save(transaction(user, "recurring:r1:2026-01-01")))
				.isInstanceOf(DuplicateKeyException.class);
		transactionRepository.save(transaction("other-" + user, "recurring:r1:2026-01-01"));
		transactionRepository.save(transaction(user, null));
		transactionRepository.save(transaction(user, null));

		contributionRepository.save(contribution(user, "req-1"));
		assertThatThrownBy(() -> contributionRepository.save(contribution(user, "req-1")))
				.isInstanceOf(DuplicateKeyException.class);
		contributionRepository.save(contribution(user, null));
		contributionRepository.save(contribution(user, null));

		UserSettings first = new UserSettings();
		first.setUserId(user);
		settingsRepository.save(first);
		UserSettings second = new UserSettings();
		second.setUserId(user);
		assertThatThrownBy(() -> settingsRepository.save(second)).isInstanceOf(DuplicateKeyException.class);
	}

	private Transaction transaction(String userId, String sourceKey) {
		Transaction t = new Transaction();
		t.setUserId(userId);
		t.setSourceKey(sourceKey);
		t.setTitle("t");
		t.setAmount(BigDecimal.ONE);
		t.setType(TransactionType.EXPENSE);
		t.setDate(LocalDate.of(2026, 1, 1));
		return t;
	}

	private GoalContribution contribution(String userId, String requestId) {
		GoalContribution c = new GoalContribution();
		c.setUserId(userId);
		c.setGoalId("g");
		c.setRequestId(requestId);
		c.setType(ContributionType.CONTRIBUTION);
		c.setAmount(BigDecimal.ONE);
		c.setDate(LocalDate.of(2026, 1, 1));
		return c;
	}

	// ---- stored format -------------------------------------------------------------------------------------

	@Test
	void datesAreStoredAtAppZoneMidnightAndMoneyAsDecimal128() throws Exception {
		Session s = register();
		String acc = account(s, "Main", "5000");
		String id = idOf(call(post("/api/transactions"), s,
				transactionJson(acc, "EXPENSE", categoryId(s, "Food"), LocalDate.of(2026, 3, 9), "1234567.89"))
				.andExpect(status().isCreated()));

		Document raw = mongoTemplate.getCollection("transactions").find(new Document("_id", new ObjectId(id))).first();
		assertThat(raw).isNotNull();
		assertThat(raw.get("date")).isInstanceOf(Date.class);
		assertThat(((Date) raw.get("date")).toInstant())
				.isEqualTo(LocalDate.of(2026, 3, 9).atStartOfDay(APP_ZONE).toInstant());
		assertThat(raw.get("amount")).isInstanceOf(Decimal128.class);
		assertThat(((Decimal128) raw.get("amount")).bigDecimalValue()).isEqualByComparingTo("1234567.89");

		Transaction loaded = transactionRepository.findById(id).orElseThrow();
		assertThat(loaded.getDate()).isEqualTo(LocalDate.of(2026, 3, 9));
		assertThat(loaded.getAmount()).isEqualByComparingTo("1234567.89");
		assertThat(raw.get("userId")).isEqualTo(s.userId());
	}

	// ---- derived queries -----------------------------------------------------------------------------------

	@Test
	void derivedQueriesAndDateRangeSearchWork() throws Exception {
		Session s = register();
		Session other = register();
		String a = account(s, "A", "1000");
		String b = account(s, "B", "0");
		String food = categoryId(s, "Food");
		call(post("/api/transactions"), s, transactionJson(a, "EXPENSE", food, today(), "10")).andExpect(status().isCreated());
		call(post("/api/transfers"), s, "{\"fromAccountId\":\"" + a + "\",\"toAccountId\":\"" + b
				+ "\",\"amount\":5,\"date\":\"" + today() + "\"}").andExpect(status().isCreated());
		String bill = idOf(call(post("/api/bills"), s, "{\"name\":\"P\",\"amount\":7,\"categoryId\":\"" + food
				+ "\",\"accountId\":\"" + a + "\",\"dueDate\":\"" + today().plusDays(3) + "\",\"frequency\":\"MONTHLY\"}")
				.andExpect(status().isCreated()));
		call(post("/api/bills/" + bill + "/pay"), s, null).andExpect(status().isOk());

		assertThat(transactionRepository.existsByUserIdAndAccountId(s.userId(), a)).isTrue();
		assertThat(transactionRepository.existsByUserIdAndAccountId(other.userId(), a)).isFalse();
		assertThat(transactionRepository.existsByUserIdAndCategoryId(s.userId(), food)).isTrue();
		assertThat(transferRepository.existsByUserIdAndFromAccountId(s.userId(), a)).isTrue();
		assertThat(transferRepository.existsByUserIdAndToAccountId(s.userId(), b)).isTrue();
		assertThat(transferRepository.existsByUserIdAndToAccountId(s.userId(), a)).isFalse();
		assertThat(transactionRepository.findByUserIdAndSourceKeyStartingWith(s.userId(), "bill:" + bill + ":")).hasSize(1);
		assertThat(transactionRepository.findByUserIdAndSourceKeyStartingWith(other.userId(), "bill:" + bill + ":")).isEmpty();
		assertThat(categoryRepository.findByUserId(s.userId())).hasSize(9);

		var onToday = new TransactionFilter(null, null, null, today(), today());
		var afterToday = new TransactionFilter(null, null, null, today().plusDays(1), null);
		assertThat(transactionRepository.search(s.userId(), onToday)).hasSize(2);
		assertThat(transactionRepository.search(s.userId(), afterToday)).isEmpty();
		assertThat(transactionRepository.search(s.userId(), new TransactionFilter(TransactionType.EXPENSE, a, food, null, null)))
				.hasSize(2);
	}

	@Test
	void deletesAreScopedToTheUser() throws Exception {
		Session s = register();
		Session other = register();
		for (Session who : List.of(s, other)) {
			String acc = account(who, "Main", "100");
			call(post("/api/transactions"), who, transactionJson(acc, "EXPENSE", categoryId(who, "Food"), today(), "5"));
		}

		call(delete("/api/data"), s, null).andExpect(status().isNoContent());

		assertThat(accountRepository.findByUserId(s.userId())).isEmpty();
		assertThat(transactionRepository.search(s.userId(), new TransactionFilter(null, null, null, null, null))).isEmpty();
		assertThat(categoryRepository.findByUserId(s.userId())).hasSize(9);
		assertThat(accountRepository.findByUserId(other.userId())).hasSize(1);
		assertThat(transactionRepository.search(other.userId(), new TransactionFilter(null, null, null, null, null))).hasSize(1);
		assertThat(budgetRepository.findByUserId(s.userId())).isEmpty();
		assertThat(goalRepository.findByUserId(s.userId())).isEmpty();
	}

	// ---- atomicity and idempotency ---------------------------------------------------------------------------

	@Test
	void concurrentPaymentsOfTheSameBillCyclePayExactlyOnce() throws Exception {
		Session s = register();
		String acc = account(s, "Main", "1000");
		LocalDate due = today().plusDays(2);
		String bill = idOf(call(post("/api/bills"), s, "{\"name\":\"Power\",\"amount\":100,\"categoryId\":\""
				+ categoryId(s, "Utilities") + "\",\"accountId\":\"" + acc + "\",\"dueDate\":\"" + due
				+ "\",\"frequency\":\"MONTHLY\"}").andExpect(status().isCreated()));

		List<Integer> statuses = runConcurrently(8, () -> call(post("/api/bills/" + bill + "/pay?dueDate=" + due), s, null)
				.andReturn().getResponse().getStatus());

		assertThat(statuses.stream().filter(code -> code == 200).count()).isEqualTo(1);
		assertThat(statuses.stream().filter(code -> code == 409).count()).isEqualTo(7);
		assertThat(transactionRepository.findByUserIdAndSourceKeyStartingWith(s.userId(), "bill:" + bill + ":")).hasSize(1);
		assertThat(billRepository.findById(bill).orElseThrow().getDueDate()).isEqualTo(due.plusMonths(1));
		call(get("/api/accounts/" + acc), s, null).andExpect(status().isOk());
	}

	@Test
	void applyPaymentIsACompareAndSet() throws Exception {
		Session s = register();
		String acc = account(s, "Main", "1000");
		LocalDate due = today().plusDays(5);
		String bill = idOf(call(post("/api/bills"), s, "{\"name\":\"One\",\"amount\":10,\"categoryId\":\""
				+ categoryId(s, "Utilities") + "\",\"accountId\":\"" + acc + "\",\"dueDate\":\"" + due
				+ "\",\"frequency\":\"ONE_TIME\"}").andExpect(status().isCreated()));

		assertThat(billRepository.applyPayment(bill, s.userId(), due.plusDays(1), null, today())).isFalse();
		assertThat(billRepository.applyPayment(bill, "someone-else", due, null, today())).isFalse();
		assertThat(billRepository.applyPayment(bill, s.userId(), due, null, today())).isTrue();
		assertThat(billRepository.applyPayment(bill, s.userId(), due, null, today())).isFalse();
		var paid = billRepository.findById(bill).orElseThrow();
		assertThat(paid.getStatus()).isEqualTo(BillPaymentState.PAID);
		assertThat(paid.getPaidDate()).isEqualTo(today());
	}

	@Test
	void concurrentRecurringGenerationCreatesEachOccurrenceOnce() throws Exception {
		Session s = register();
		String acc = account(s, "Main", "1000");
		Recurring rule = new Recurring();
		rule.setUserId(s.userId());
		rule.setTitle("Daily");
		rule.setAmount(BigDecimal.TEN);
		rule.setType(TransactionType.EXPENSE);
		rule.setCategoryId(categoryId(s, "Food"));
		rule.setAccountId(acc);
		rule.setFrequency(Frequency.DAILY);
		rule.setStartDate(today().minusDays(3));
		rule.setNextDueDate(today().minusDays(3));
		rule.setStatus(RecurringStatus.ACTIVE);
		rule.setCreatedAt(Instant.now());
		rule.setUpdatedAt(Instant.now());
		rule = recurringRepository.save(rule);
		String id = rule.getId();

		runConcurrently(8, () -> recurringService.processDue(s.userId()));

		List<Transaction> generated = transactionRepository.findByUserIdAndSourceKeyStartingWith(s.userId(), "recurring:" + id + ":");
		assertThat(generated).hasSize(4);
		assertThat(generated.stream().map(Transaction::getSourceKey).distinct().count()).isEqualTo(4);
		assertThat(recurringRepository.findById(id).orElseThrow().getNextDueDate()).isEqualTo(today().plusDays(1));
		assertThat(recurringService.processDue(s.userId())).isZero();
	}

	// ---- export / import on the real database --------------------------------------------------------------------

	@Test
	void exportImportRoundTripOnTheRealDatabase() throws Exception {
		Session from = register();
		Session to = register();
		String a = account(from, "Main", "5000");
		String b = account(from, "Savings", "100");
		String food = categoryId(from, "Food");
		call(post("/api/transactions"), from, transactionJson(a, "EXPENSE", food, today(), "250.25")).andExpect(status().isCreated());
		call(post("/api/transfers"), from, "{\"fromAccountId\":\"" + a + "\",\"toAccountId\":\"" + b
				+ "\",\"amount\":300,\"date\":\"" + today() + "\"}").andExpect(status().isCreated());
		call(post("/api/goals"), from, "{\"name\":\"G\",\"targetAmount\":900,\"currentAmount\":100,\"targetDate\":\""
				+ today().plusDays(60) + "\",\"category\":\"GENERAL\",\"priority\":\"LOW\"}").andExpect(status().isCreated());
		call(post("/api/budgets"), from, "{\"name\":\"B\",\"categoryId\":\"" + food + "\",\"amount\":500,"
				+ "\"period\":\"YEARLY\",\"year\":" + today().getYear() + "}").andExpect(status().isCreated());

		String export = call(get("/api/data/export"), from, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		call(post("/api/data/import"), to, export).andExpect(status().isOk());
		call(post("/api/data/import"), to, export).andExpect(status().isOk());

		assertThat(accountRepository.findByUserId(to.userId())).hasSize(2);
		assertThat(transactionRepository.search(to.userId(), new TransactionFilter(null, null, null, null, null))).hasSize(1);
		assertThat(transferRepository.findByUserId(to.userId())).hasSize(1);
		assertThat(goalRepository.findByUserId(to.userId())).hasSize(1);
		assertThat(contributionRepository.findByUserId(to.userId())).hasSize(1);
		assertThat(categoryRepository.findByUserId(to.userId())).hasSize(9);
		assertThat(accountRepository.findByUserId(from.userId())).hasSize(2);

		String fromBalances = call(get("/api/accounts"), from, null).andReturn().getResponse().getContentAsString();
		String toBalances = call(get("/api/accounts"), to, null).andReturn().getResponse().getContentAsString();
		assertThat((List<Object>) JsonPath.read(toBalances, "$[*].balance"))
				.containsExactlyInAnyOrderElementsOf(JsonPath.read(fromBalances, "$[*].balance"));
	}
}
