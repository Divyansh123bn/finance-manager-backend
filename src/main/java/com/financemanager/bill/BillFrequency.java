package com.financemanager.bill;

import com.financemanager.recurring.Frequency;

public enum BillFrequency {
	ONE_TIME(null), WEEKLY(Frequency.WEEKLY), MONTHLY(Frequency.MONTHLY), QUARTERLY(Frequency.QUARTERLY),
	YEARLY(Frequency.YEARLY);

	private final Frequency schedule;

	BillFrequency(Frequency schedule) {
		this.schedule = schedule;
	}

	/** Schedule used to find the next due date; null for one-time bills. */
	public Frequency schedule() {
		return schedule;
	}
}
