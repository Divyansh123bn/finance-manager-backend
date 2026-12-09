package com.financemanager.account;

import com.financemanager.common.exception.DuplicateResourceException;
import com.financemanager.common.exception.InvalidRequestException;
import com.financemanager.common.exception.ResourceInUseException;
import com.financemanager.goal.GoalContributionRepository;
import com.financemanager.common.exception.ResourceNotFoundException;
import com.financemanager.transaction.TransactionRepository;
import com.financemanager.transfer.TransferRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class AccountService {

	private static final String DEFAULT_CURRENCY = "INR";

	private final AccountRepository accountRepository;
	private final TransactionRepository transactionRepository;

	private final GoalContributionRepository contributionRepository;
	private final TransferRepository transferRepository;
	private final AccountBalanceService balanceService;

	public AccountService(AccountRepository accountRepository, TransactionRepository transactionRepository,
			GoalContributionRepository contributionRepository, TransferRepository transferRepository,
			AccountBalanceService balanceService) {
		this.transferRepository = transferRepository;
		this.balanceService = balanceService;
		this.accountRepository = accountRepository;
		this.transactionRepository = transactionRepository;
		this.contributionRepository = contributionRepository;
	}

	public AccountResponse create(String userId, AccountRequest request) {
		String name = request.name().trim();
		assertNameAvailable(userId, name, null);
		Account account = new Account();
		account.setUserId(userId);
		account.setCreatedAt(Instant.now());
		account.setActive(request.isActive() == null || request.isActive());
		apply(account, request, name);
		return respond(userId, accountRepository.save(account));
	}

	public List<AccountResponse> list(String userId) {
		List<Account> accounts = accountRepository.findByUserId(userId).stream()
				.sorted(Comparator.comparing(Account::getCreatedAt)).toList();
		Map<String, BigDecimal> balances = balanceService.balances(userId, accounts);
		return accounts.stream().map(a -> AccountResponse.from(a, balances.get(a.getId()))).toList();
	}

	private AccountResponse respond(String userId, Account account) {
		return AccountResponse.from(account, balanceService.balance(userId, account, null));
	}

	public AccountResponse get(String userId, String id) {
		return respond(userId, findOwned(userId, id));
	}

	public AccountResponse update(String userId, String id, AccountRequest request) {
		Account account = findOwned(userId, id);
		String name = request.name().trim();
		assertNameAvailable(userId, name, id);
		if (request.isActive() != null) {
			account.setActive(request.isActive());
		}
		apply(account, request, name);
		return respond(userId, accountRepository.save(account));
	}

	public void delete(String userId, String id) {
		Account account = findOwned(userId, id);
		if (transactionRepository.existsByUserIdAndAccountId(userId, id)
				|| transferRepository.existsByUserIdAndFromAccountId(userId, id)
				|| transferRepository.existsByUserIdAndToAccountId(userId, id)
				|| contributionRepository.existsByUserIdAndAccountId(userId, id)) {
			throw new ResourceInUseException(
					"Account has transactions, transfers or goal contributions and cannot be deleted");
		}
		accountRepository.delete(account);
	}

	/** Account owned by the user and not archived; used by modules that attach money flows to an account. */
	public Account requireActive(String userId, String accountId) {
		Account account = findOwned(userId, accountId);
		if (!account.isActive()) {
			throw new InvalidRequestException("Select an active account");
		}
		return account;
	}

	private Account findOwned(String userId, String id) {
		return accountRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new ResourceNotFoundException("Account not found"));
	}

	private void assertNameAvailable(String userId, String name, String excludeId) {
		accountRepository.findByUserIdAndNameIgnoreCase(userId, name)
				.filter(existing -> !existing.getId().equals(excludeId))
				.ifPresent(existing -> {
					throw new DuplicateResourceException("An account with this name already exists");
				});
	}

	private void apply(Account account, AccountRequest request, String name) {
		account.setName(name);
		account.setType(request.type());
		account.setOpeningBalance(request.openingBalance());
		account.setCurrency(request.currency() == null ? DEFAULT_CURRENCY : request.currency());
		account.setDescription(request.description() == null ? "" : request.description().trim());
		account.setUpdatedAt(Instant.now());
	}
}
