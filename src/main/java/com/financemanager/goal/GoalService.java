package com.financemanager.goal;

import com.financemanager.account.Account;
import com.financemanager.account.AccountBalanceService;
import com.financemanager.account.AccountRepository;
import com.financemanager.account.AccountService;
import com.financemanager.common.exception.ConflictException;
import com.financemanager.common.exception.InvalidRequestException;
import com.financemanager.common.exception.ResourceNotFoundException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Goal rules (same as the frontend), validated against freshly loaded data right before writing:
 * - a goal's running saved amount never goes below zero at any point in time;
 * - a linked account is never overdrawn by a contribution (or by removing a withdrawal);
 * - a repeated request with the same requestId is recorded once;
 * - only active goals receive contributions; a goal completes when the target is reached.
 * Saved amounts and account balances are derived from entries, never stored.
 */
@Service
public class GoalService {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	private final GoalRepository goalRepository;
	private final GoalContributionRepository contributionRepository;
	private final AccountRepository accountRepository;
	private final AccountService accountService;
	private final AccountBalanceService balanceService;
	private final Clock clock;

	public GoalService(GoalRepository goalRepository, GoalContributionRepository contributionRepository,
			AccountRepository accountRepository, AccountService accountService,
			AccountBalanceService balanceService, Clock clock) {
		this.goalRepository = goalRepository;
		this.contributionRepository = contributionRepository;
		this.accountRepository = accountRepository;
		this.accountService = accountService;
		this.balanceService = balanceService;
		this.clock = clock;
	}

	public GoalResponse create(String userId, GoalRequest request) {
		LocalDate today = today();
		BigDecimal initial = request.currentAmount() == null ? BigDecimal.ZERO : request.currentAmount();
		if (initial.compareTo(request.targetAmount()) > 0) {
			throw new InvalidRequestException("Saved amount cannot exceed the target");
		}
		if (!request.targetDate().isAfter(today)) {
			throw new InvalidRequestException("Target date must be in the future");
		}
		validateAccount(userId, request.accountId());

		Goal goal = new Goal();
		goal.setUserId(userId);
		goal.setStatus(GoalStatus.ACTIVE);
		goal.setCreatedAt(Instant.now());
		apply(goal, request);
		goal = goalRepository.save(goal);
		if (initial.signum() > 0) {
			// The starting balance is created here and only here (key "initial:<goalId>", unique per user), so a client
			// must not post its own. If it cannot be stored, the goal is removed again instead of being left without it.
			try {
				contributionRepository.save(newEntry(userId, goal.getId(), ContributionType.CONTRIBUTION, initial, today,
						null, "Starting balance", "initial:" + goal.getId()));
				goal = completeIfTargetReached(goal, today);
			} catch (RuntimeException ex) {
				contributionRepository.deleteByUserIdAndGoalId(userId, goal.getId());
				goalRepository.delete(goal);
				throw ex;
			}
		}
		return toResponse(goal, entriesOf(userId, goal.getId()));
	}

	public List<GoalResponse> list(String userId) {
		List<GoalContribution> all = contributionRepository.findByUserId(userId);
		return goalRepository.findByUserId(userId).stream()
				.sorted(Comparator.comparing(Goal::getCreatedAt).reversed())
				.map(g -> toResponse(g, all.stream().filter(e -> e.getGoalId().equals(g.getId())).toList())).toList();
	}

	public GoalResponse get(String userId, String id) {
		Goal goal = findOwned(userId, id);
		return toResponse(goal, entriesOf(userId, id));
	}

	public GoalResponse update(String userId, String id, GoalRequest request) {
		Goal goal = findOwned(userId, id);
		validateAccount(userId, request.accountId());
		apply(goal, request);
		goal = completeIfTargetReached(goal, today());
		return toResponse(goal, entriesOf(userId, id));
	}

	/** Deleting a goal also deletes its entries, as long as that does not overdraw a linked account. */
	public void delete(String userId, String id) {
		Goal goal = findOwned(userId, id);
		List<GoalContribution> entries = entriesOf(userId, id);
		Set<String> accountIds = new LinkedHashSet<>();
		entries.stream().map(GoalContribution::getAccountId).filter(a -> a != null).forEach(accountIds::add);
		for (String accountId : accountIds) {
			BigDecimal returned = entries.stream().filter(e -> accountId.equals(e.getAccountId()))
					.map(e -> e.getType() == ContributionType.CONTRIBUTION ? e.getAmount() : e.getAmount().negate())
					.reduce(BigDecimal.ZERO, BigDecimal::add);
			assertAccountCanTake(userId, accountId, returned.negate());
		}
		entries.forEach(contributionRepository::delete);
		goalRepository.delete(goal);
	}

	/** Same transitions as the frontend: pause an active goal, complete an active/paused one, reopen/resume others. */
	public GoalResponse setStatus(String userId, String id, GoalStatus status) {
		Goal goal = findOwned(userId, id);
		boolean allowed = switch (status) {
			case PAUSED -> goal.getStatus() == GoalStatus.ACTIVE;
			case COMPLETED -> goal.getStatus() == GoalStatus.ACTIVE || goal.getStatus() == GoalStatus.PAUSED;
			case ACTIVE -> goal.getStatus() == GoalStatus.PAUSED || goal.getStatus() == GoalStatus.COMPLETED;
		};
		if (!allowed) {
			throw new ConflictException("A " + goal.getStatus().name().toLowerCase() + " goal cannot be set to "
					+ status.name().toLowerCase());
		}
		goal.setStatus(status);
		goal.setCompletedDate(status == GoalStatus.COMPLETED ? today() : null);
		goal.setUpdatedAt(Instant.now());
		return toResponse(goalRepository.save(goal), entriesOf(userId, id));
	}

	public ContributionResponse addEntry(String userId, String goalId, ContributionRequest request) {
		Goal goal = findOwned(userId, goalId);
		LocalDate today = today();
		if (request.date().isAfter(today)) {
			throw new InvalidRequestException("Date cannot be in the future");
		}
		validateAccount(userId, request.accountId());
		if (request.type() == ContributionType.CONTRIBUTION && goal.getStatus() != GoalStatus.ACTIVE) {
			throw new ConflictException("Only active goals can receive contributions. "
					+ (goal.getStatus() == GoalStatus.PAUSED ? "Resume" : "Reopen") + " the goal first.");
		}
		if (request.requestId() != null && contributionRepository.existsByUserIdAndRequestId(userId, request.requestId())) {
			throw new ConflictException("This contribution was already recorded");
		}

		GoalContribution entry = newEntry(userId, goalId, request.type(), request.amount(), request.date(),
				request.accountId(), request.notes() == null ? "" : request.notes().trim(), request.requestId());
		List<GoalContribution> after = new ArrayList<>(entriesOf(userId, goalId));
		after.add(entry);
		assertLedgerValid(after);
		if (entry.getType() == ContributionType.CONTRIBUTION && entry.getAccountId() != null) {
			assertAccountCanTake(userId, entry.getAccountId(), entry.getAmount());
		}
		try {
			entry = contributionRepository.save(entry);
		} catch (DuplicateKeyException ex) {
			throw new ConflictException("This contribution was already recorded");
		}
		completeIfTargetReached(goal, today);
		return ContributionResponse.from(entry);
	}

	public List<ContributionResponse> listEntries(String userId, String goalId) {
		findOwned(userId, goalId);
		return entriesOf(userId, goalId).stream()
				.sorted(Comparator.comparing(GoalContribution::getDate).thenComparing(GoalContribution::getCreatedAt).reversed())
				.map(ContributionResponse::from).toList();
	}

	/** Every contribution and withdrawal of the user across all goals, newest first. */
	public List<ContributionResponse> listAllEntries(String userId) {
		return contributionRepository.findByUserId(userId).stream()
				.sorted(Comparator.comparing(GoalContribution::getDate).thenComparing(GoalContribution::getCreatedAt).reversed())
				.map(ContributionResponse::from).toList();
	}

	/**
	 * Edits type, amount, date, account and notes of an entry (requestId and goal never change). The same checks as
	 * adding apply: the goal's running amount stays non-negative and no account is pushed below zero by the change.
	 */
	public ContributionResponse updateEntry(String userId, String goalId, String entryId, ContributionRequest request) {
		Goal goal = findOwned(userId, goalId);
		GoalContribution existing = contributionRepository.findByIdAndUserIdAndGoalId(entryId, userId, goalId)
				.orElseThrow(() -> new ResourceNotFoundException("Entry not found"));
		LocalDate today = today();
		if (request.date().isAfter(today)) {
			throw new InvalidRequestException("Date cannot be in the future");
		}
		validateAccount(userId, request.accountId());

		GoalContribution updated = newEntry(userId, goalId, request.type(), request.amount(), request.date(),
				request.accountId(), request.notes() == null ? "" : request.notes().trim(), existing.getRequestId());
		updated.setId(existing.getId());
		updated.setCreatedAt(existing.getCreatedAt());

		List<GoalContribution> after = entriesOf(userId, goalId).stream()
				.map(e -> e.getId().equals(entryId) ? updated : e).toList();
		assertLedgerValid(after);

		for (String accountId : accountsTouched(existing, updated)) {
			BigDecimal delta = accountEffect(updated, accountId).subtract(accountEffect(existing, accountId));
			if (delta.signum() < 0) {
				assertAccountCanTake(userId, accountId, delta.negate());
			}
		}
		GoalContribution saved = contributionRepository.save(updated);
		completeIfTargetReached(goal, today);
		return ContributionResponse.from(saved);
	}

	private static Set<String> accountsTouched(GoalContribution a, GoalContribution b) {
		Set<String> ids = new LinkedHashSet<>();
		if (a.getAccountId() != null) {
			ids.add(a.getAccountId());
		}
		if (b.getAccountId() != null) {
			ids.add(b.getAccountId());
		}
		return ids;
	}

	/** Effect of an entry on an account balance: contributions take money out, withdrawals put it back. */
	private static BigDecimal accountEffect(GoalContribution e, String accountId) {
		if (!accountId.equals(e.getAccountId())) {
			return BigDecimal.ZERO;
		}
		return e.getType() == ContributionType.CONTRIBUTION ? e.getAmount().negate() : e.getAmount();
	}

	public void removeEntry(String userId, String goalId, String entryId) {
		findOwned(userId, goalId);
		GoalContribution entry = contributionRepository.findByIdAndUserIdAndGoalId(entryId, userId, goalId)
				.orElseThrow(() -> new ResourceNotFoundException("Entry not found"));
		List<GoalContribution> after = entriesOf(userId, goalId).stream()
				.filter(e -> !e.getId().equals(entryId)).toList();
		assertLedgerValid(after);
		if (entry.getType() == ContributionType.WITHDRAWAL && entry.getAccountId() != null) {
			assertAccountCanTake(userId, entry.getAccountId(), entry.getAmount());
		}
		contributionRepository.delete(entry);
	}

	private Goal completeIfTargetReached(Goal goal, LocalDate today) {
		if (goal.getStatus() == GoalStatus.ACTIVE
				&& saved(entriesOf(goal.getUserId(), goal.getId())).compareTo(goal.getTargetAmount()) >= 0) {
			goal.setStatus(GoalStatus.COMPLETED);
			goal.setCompletedDate(today);
			goal.setUpdatedAt(Instant.now());
			return goalRepository.save(goal);
		}
		return goal;
	}

	/** The running saved amount must never go below zero (contributions come before withdrawals on the same day). */
	private static void assertLedgerValid(List<GoalContribution> entries) {
		BigDecimal running = BigDecimal.ZERO;
		List<GoalContribution> chronological = entries.stream()
				.sorted(Comparator.comparing(GoalContribution::getDate)
						.thenComparing(e -> e.getType() == ContributionType.WITHDRAWAL)
						.thenComparing(GoalContribution::getCreatedAt))
				.toList();
		for (GoalContribution e : chronological) {
			running = running.add(signed(e));
			if (running.signum() < 0) {
				throw new InvalidRequestException(
						"The withdrawal on " + e.getDate() + " would exceed the amount saved at that time");
			}
		}
	}

	/** The account must not end up negative because of taking `amount` out of it (already-negative may not worsen). */
	private void assertAccountCanTake(String userId, String accountId, BigDecimal amount) {
		if (amount.signum() <= 0) {
			return;
		}
		Account account = accountRepository.findByIdAndUserId(accountId, userId).orElse(null);
		if (account != null && balanceService.balance(userId, account, null).subtract(amount).signum() < 0) {
			throw new InvalidRequestException(account.getName() + " does not have enough balance for this change");
		}
	}

	private void validateAccount(String userId, String accountId) {
		if (accountId != null && !accountId.isBlank()) {
			accountService.requireActive(userId, accountId);
		}
	}

	private void apply(Goal goal, GoalRequest request) {
		goal.setName(request.name().trim());
		goal.setDescription(request.description() == null ? "" : request.description().trim());
		goal.setTargetAmount(request.targetAmount());
		goal.setTargetDate(request.targetDate());
		goal.setCategory(request.category());
		goal.setPriority(request.priority());
		goal.setAccountId(request.accountId() == null || request.accountId().isBlank() ? null : request.accountId());
		goal.setUpdatedAt(Instant.now());
	}

	private GoalContribution newEntry(String userId, String goalId, ContributionType type, BigDecimal amount,
			LocalDate date, String accountId, String notes, String requestId) {
		Instant now = Instant.now();
		GoalContribution e = new GoalContribution();
		e.setUserId(userId);
		e.setGoalId(goalId);
		e.setType(type);
		e.setAmount(amount);
		e.setDate(date);
		e.setAccountId(accountId == null || accountId.isBlank() ? null : accountId);
		e.setNotes(notes);
		e.setRequestId(requestId);
		e.setCreatedAt(now);
		e.setUpdatedAt(now);
		return e;
	}

	private GoalResponse toResponse(Goal g, List<GoalContribution> entries) {
		BigDecimal saved = saved(entries);
		BigDecimal remaining = g.getTargetAmount().subtract(saved).max(BigDecimal.ZERO);
		BigDecimal percent = saved.multiply(HUNDRED).divide(g.getTargetAmount(), 2, RoundingMode.HALF_UP);
		return new GoalResponse(g.getId(), g.getName(), g.getDescription(), g.getTargetAmount(), g.getTargetDate(),
				g.getCategory(), g.getPriority(), g.getStatus(), g.getAccountId(), g.getCompletedDate(), saved,
				remaining.setScale(2, RoundingMode.HALF_UP), percent, g.getCreatedAt(), g.getUpdatedAt());
	}

	private static BigDecimal saved(List<GoalContribution> entries) {
		return entries.stream().map(GoalService::signed).reduce(BigDecimal.ZERO, BigDecimal::add)
				.setScale(2, RoundingMode.HALF_UP);
	}

	private static BigDecimal signed(GoalContribution e) {
		return e.getType() == ContributionType.CONTRIBUTION ? e.getAmount() : e.getAmount().negate();
	}

	private List<GoalContribution> entriesOf(String userId, String goalId) {
		return contributionRepository.findByUserIdAndGoalId(userId, goalId);
	}

	private Goal findOwned(String userId, String id) {
		return goalRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new ResourceNotFoundException("Goal not found"));
	}

	private LocalDate today() {
		return LocalDate.now(clock);
	}
}
