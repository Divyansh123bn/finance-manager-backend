package com.financemanager.data;

import com.financemanager.account.AccountResponse;
import com.financemanager.bill.BillResponse;
import com.financemanager.budget.BudgetResponse;
import com.financemanager.category.CategoryResponse;
import com.financemanager.goal.ContributionResponse;
import com.financemanager.goal.GoalResponse;
import com.financemanager.recurring.RecurringResponse;
import com.financemanager.settings.SettingsData;
import com.financemanager.transaction.TransactionResponse;
import com.financemanager.transfer.TransferResponse;

import java.time.Instant;
import java.util.List;

/**
 * Backup document. Same envelope and collection names as the frontend backup ("finance-manager-backup" v1).
 * Records are the API response records; derived fields (balance, spent, displayStatus, ...) are ignored on import.
 */
public record BackupFile(String format, Integer version, Instant exportedAt, SettingsData settings, Data data) {

	public static final String FORMAT = "finance-manager-backup";
	public static final int VERSION = 1;

	public record Data(
			List<CategoryResponse> categories,
			List<AccountResponse> accounts,
			List<TransactionResponse> transactions,
			List<TransferResponse> transfers,
			List<BudgetResponse> budgets,
			List<RecurringResponse> recurring,
			List<BillResponse> bills,
			List<GoalResponse> goals,
			List<ContributionResponse> contributions) {
	}

	public record ImportResult(int categories, int accounts, int transactions, int transfers, int budgets,
			int recurring, int bills, int goals, int contributions) {
	}
}
