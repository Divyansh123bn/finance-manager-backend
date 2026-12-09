package com.financemanager.goal;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A contribution or withdrawal on a goal. With an accountId it moves money out of (contribution) or into
 * (withdrawal) that account. Entries are not transactions, so they never count as income or expenses.
 */
@Getter
@Setter
@CompoundIndex(name = "user_goal", def = "{'userId': 1, 'goalId': 1}")
@CompoundIndex(name = "user_request_id", def = "{'userId': 1, 'requestId': 1}", unique = true,
		partialFilter = "{'requestId': {'$type': 'string'}}")
@Document(collection = "goal_contributions")
public class GoalContribution {

	@Id
	private String id;
	private String userId;
	private String goalId;
	private ContributionType type;
	private BigDecimal amount;
	private LocalDate date;
	private String accountId;
	private String notes;
	/** Client-supplied idempotency key: a repeated request with the same key is recorded once. */
	private String requestId;
	private Instant createdAt;
	private Instant updatedAt;
}
