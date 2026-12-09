package com.financemanager.bill;

import java.time.LocalDate;

public interface BillRepositoryCustom {

	/**
	 * Atomically records a payment: only if the bill still belongs to the user, is PENDING and is still on the due
	 * date that was paid. Sets the new state and returns true; returns false if another request got there first.
	 * newDueDate is the next cycle of a recurring bill (null for a one-time bill, which becomes PAID on paidDate).
	 */
	boolean applyPayment(String id, String userId, LocalDate paidDueDate, LocalDate newDueDate, LocalDate paidDate);
}
