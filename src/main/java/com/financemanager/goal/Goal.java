package com.financemanager.goal;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** The saved amount is not stored; it is derived from the goal's contributions and withdrawals. */
@Getter
@Setter
@Document(collection = "goals")
public class Goal {

	@Id
	private String id;
	@Indexed
	private String userId;
	private String name;
	private String description;
	private BigDecimal targetAmount;
	private LocalDate targetDate;
	private GoalCategory category;
	private GoalPriority priority;
	private GoalStatus status;
	private String accountId;
	private LocalDate completedDate;
	private Instant createdAt;
	private Instant updatedAt;
}
