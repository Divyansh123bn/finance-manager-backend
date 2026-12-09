package com.financemanager.recurring;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Generates due recurring transactions for all users. Safe to run on several instances at once: the unique
 * source key on transactions prevents duplicates.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "app.recurring.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class RecurringScheduler {

	private static final Logger log = LoggerFactory.getLogger(RecurringScheduler.class);

	private final RecurringService recurringService;

	public RecurringScheduler(RecurringService recurringService) {
		this.recurringService = recurringService;
	}

	@Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
	void generateDueTransactions() {
		int created = recurringService.processAllDue();
		if (created > 0) {
			log.info("Generated {} recurring transaction(s)", created);
		}
	}
}
