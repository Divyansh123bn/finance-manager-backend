package com.financemanager.account;

import com.financemanager.goal.ContributionType;
import com.financemanager.goal.GoalContribution;
import com.financemanager.goal.GoalContributionRepository;
import com.financemanager.transaction.Transaction;
import com.financemanager.transaction.TransactionFilter;
import com.financemanager.transaction.TransactionRepository;
import com.financemanager.transaction.TransactionType;
import com.financemanager.transfer.Transfer;
import com.financemanager.transfer.TransferRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Single source of truth for account balances (same formula as the frontend):
 * opening balance + income - expenses + transfers in - transfers out - goal contributions + goal withdrawals.
 */
@Service
public class AccountBalanceService {

	private final TransactionRepository transactionRepository;
	private final TransferRepository transferRepository;
	private final GoalContributionRepository contributionRepository;

	public AccountBalanceService(TransactionRepository transactionRepository, TransferRepository transferRepository,
			GoalContributionRepository contributionRepository) {
		this.transactionRepository = transactionRepository;
		this.transferRepository = transferRepository;
		this.contributionRepository = contributionRepository;
	}

	/** Balance of one account; excludeTransferId leaves one transfer out (used when that transfer is edited). */
	public BigDecimal balance(String userId, Account account, String excludeTransferId) {
		List<Transaction> transactions = transactionRepository.search(userId,
				new TransactionFilter(null, account.getId(), null, null, null));
		List<Transfer> transfers = transferRepository.findByUserId(userId);
		List<GoalContribution> entries = contributionRepository.findByUserIdAndAccountId(userId, account.getId());
		return compute(account, transactions, transfers, entries, excludeTransferId);
	}

	/** Balances of many accounts with one load of the user's data. */
	public Map<String, BigDecimal> balances(String userId, List<Account> accounts) {
		if (accounts.isEmpty()) {
			return Map.of();
		}
		List<Transaction> transactions = transactionRepository.search(userId,
				new TransactionFilter(null, null, null, null, null));
		List<Transfer> transfers = transferRepository.findByUserId(userId);
		List<GoalContribution> entries = contributionRepository.findByUserId(userId);
		Map<String, BigDecimal> result = new HashMap<>();
		for (Account account : accounts) {
			result.put(account.getId(), compute(account, transactions, transfers, entries, null));
		}
		return result;
	}

	private static BigDecimal compute(Account account, List<Transaction> transactions, List<Transfer> transfers,
			List<GoalContribution> entries, String excludeTransferId) {
		String id = account.getId();
		BigDecimal balance = account.getOpeningBalance();
		for (Transaction t : transactions) {
			if (id.equals(t.getAccountId())) {
				balance = t.getType() == TransactionType.INCOME ? balance.add(t.getAmount())
						: balance.subtract(t.getAmount());
			}
		}
		for (Transfer t : transfers) {
			if (Objects.equals(t.getId(), excludeTransferId)) {
				continue;
			}
			if (id.equals(t.getFromAccountId())) {
				balance = balance.subtract(t.getAmount());
			}
			if (id.equals(t.getToAccountId())) {
				balance = balance.add(t.getAmount());
			}
		}
		for (GoalContribution e : entries) {
			if (id.equals(e.getAccountId())) {
				balance = e.getType() == ContributionType.CONTRIBUTION ? balance.subtract(e.getAmount())
						: balance.add(e.getAmount());
			}
		}
		return balance.setScale(2, RoundingMode.HALF_UP);
	}
}
