package com.financemanager.category;

import com.financemanager.bill.BillRepository;
import com.financemanager.budget.BudgetRepository;
import com.financemanager.common.exception.DuplicateResourceException;
import com.financemanager.common.exception.InvalidRequestException;
import com.financemanager.common.exception.ResourceInUseException;
import com.financemanager.common.exception.ResourceNotFoundException;
import com.financemanager.recurring.RecurringRepository;
import com.financemanager.transaction.TransactionRepository;
import com.financemanager.transaction.TransactionType;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
public class CategoryService {

	static final String DEFAULT_COLOR = "#94a3b8";

	private record Default(String name, TransactionType type, String color) {
	}

	/** Same defaults the frontend seeds. */
	private static final List<Default> DEFAULTS = List.of(
			new Default("Salary", TransactionType.INCOME, "#16a34a"),
			new Default("Freelance", TransactionType.INCOME, "#0d9488"),
			new Default("Food", TransactionType.EXPENSE, "#f97316"),
			new Default("Rent", TransactionType.EXPENSE, "#6366f1"),
			new Default("Transport", TransactionType.EXPENSE, "#0ea5e9"),
			new Default("Shopping", TransactionType.EXPENSE, "#ec4899"),
			new Default("Entertainment", TransactionType.EXPENSE, "#a855f7"),
			new Default("Utilities", TransactionType.EXPENSE, "#eab308"),
			new Default("Others", TransactionType.EXPENSE, "#94a3b8"));

	private final CategoryRepository categoryRepository;
	private final TransactionRepository transactionRepository;
	private final BudgetRepository budgetRepository;
	private final RecurringRepository recurringRepository;
	private final BillRepository billRepository;

	public CategoryService(CategoryRepository categoryRepository, TransactionRepository transactionRepository,
			BudgetRepository budgetRepository, RecurringRepository recurringRepository,
			BillRepository billRepository) {
		this.categoryRepository = categoryRepository;
		this.transactionRepository = transactionRepository;
		this.budgetRepository = budgetRepository;
		this.recurringRepository = recurringRepository;
		this.billRepository = billRepository;
	}

	public CategoryResponse create(String userId, CategoryRequest request) {
		String name = request.name().trim();
		assertNameAvailable(userId, name, request.type(), null);
		Category category = new Category();
		category.setUserId(userId);
		category.setCreatedAt(Instant.now());
		apply(category, request, name);
		return CategoryResponse.from(categoryRepository.save(category));
	}

	/** Users with no categories (registered before categories existed) get the defaults on first read. */
	public List<CategoryResponse> list(String userId) {
		List<Category> categories = categoryRepository.findByUserId(userId);
		if (categories.isEmpty()) {
			categories = seedDefaults(userId);
		}
		return categories.stream()
				.sorted(Comparator.comparing(Category::getCreatedAt).thenComparing(Category::getName))
				.map(CategoryResponse::from).toList();
	}

	public CategoryResponse get(String userId, String id) {
		return CategoryResponse.from(findOwned(userId, id));
	}

	public CategoryResponse update(String userId, String id, CategoryRequest request) {
		Category category = findOwned(userId, id);
		String name = request.name().trim();
		assertNameAvailable(userId, name, request.type(), id);
		if (category.getType() != request.type() && isInUse(userId, id)) {
			throw new ResourceInUseException("Category is in use, so its type cannot be changed");
		}
		apply(category, request, name);
		return CategoryResponse.from(categoryRepository.save(category));
	}

	public void delete(String userId, String id) {
		Category category = findOwned(userId, id);
		if (isInUse(userId, id)) {
			throw new ResourceInUseException(
					"Category has transactions, budgets, recurring items or bills and cannot be deleted");
		}
		categoryRepository.delete(category);
	}

	public List<Category> seedDefaults(String userId) {
		Instant now = Instant.now();
		List<Category> saved = new java.util.ArrayList<>();
		for (int i = 0; i < DEFAULTS.size(); i++) {
			Default d = DEFAULTS.get(i);
			Category c = new Category();
			c.setUserId(userId);
			c.setName(d.name());
			c.setType(d.type());
			c.setColor(d.color());
			// One millisecond apart so the list keeps the default order (Salary, Freelance, Food, ...).
			c.setCreatedAt(now.plusMillis(i));
			c.setUpdatedAt(now);
			saved.add(categoryRepository.save(c));
		}
		return saved;
	}

	/**
	 * One rule for every module: the category must belong to the user and have the required type. Transactions and
	 * recurring rules need the type of the item itself; budgets and bills need an expense category.
	 */
	public Category require(String userId, String categoryId, TransactionType expected) {
		Category category = findOwned(userId, categoryId);
		if (expected != null && category.getType() != expected) {
			throw new InvalidRequestException(expected == TransactionType.EXPENSE
					? "Select an expense category" : "Category must match the transaction type");
		}
		return category;
	}

	public Category requireExpense(String userId, String categoryId) {
		return require(userId, categoryId, TransactionType.EXPENSE);
	}

	private boolean isInUse(String userId, String id) {
		return transactionRepository.existsByUserIdAndCategoryId(userId, id)
				|| budgetRepository.existsByUserIdAndCategoryId(userId, id)
				|| recurringRepository.existsByUserIdAndCategoryId(userId, id)
				|| billRepository.existsByUserIdAndCategoryId(userId, id);
	}

	private void assertNameAvailable(String userId, String name, TransactionType type, String excludeId) {
		boolean taken = categoryRepository.findByUserId(userId).stream()
				.filter(c -> !Objects.equals(c.getId(), excludeId))
				.anyMatch(c -> c.getType() == type && c.getName().equalsIgnoreCase(name));
		if (taken) {
			throw new DuplicateResourceException("A category with this name already exists");
		}
	}

	private void apply(Category category, CategoryRequest request, String name) {
		category.setName(name);
		category.setType(request.type());
		category.setColor(request.color() == null ? DEFAULT_COLOR : request.color());
		category.setUpdatedAt(Instant.now());
	}

	private Category findOwned(String userId, String id) {
		return categoryRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new ResourceNotFoundException("Category not found"));
	}
}
