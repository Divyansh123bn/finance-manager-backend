package com.financemanager.transaction;

import java.util.List;

public interface TransactionRepositoryCustom {

	/** Transactions of one user matching the optional filters, newest first. */
	List<Transaction> search(String userId, TransactionFilter filter);
}
