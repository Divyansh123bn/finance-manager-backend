package com.financemanager;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Test clock whose date can be moved, so due dates, overdue bills and recurring generation are deterministic. */
public class MutableClock extends Clock {

	private Instant instant;
	private ZoneId zone = ZoneOffset.UTC;

	public MutableClock(LocalDate date) {
		setDate(date);
	}

	/** Noon UTC of the given date, in UTC. */
	public void setDate(LocalDate date) {
		this.zone = ZoneOffset.UTC;
		this.instant = date.atTime(12, 0).toInstant(ZoneOffset.UTC);
	}

	/** An exact moment seen from the given zone (the zone decides which calendar date "today" is). */
	public void setMoment(Instant moment, ZoneId zone) {
		this.instant = moment;
		this.zone = zone;
	}

	@Override
	public ZoneId getZone() {
		return zone;
	}

	@Override
	public Clock withZone(ZoneId zone) {
		return this;
	}

	@Override
	public Instant instant() {
		return instant;
	}
}
