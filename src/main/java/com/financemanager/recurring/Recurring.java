package com.financemanager.recurring;

import com.financemanager.transaction.TransactionType;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@CompoundIndex(name = "status_next_due", def = "{'status': 1, 'nextDueDate': 1}")
@CompoundIndex(name = "user_status", def = "{'userId': 1, 'status': 1}")
@Document(collection = "recurring")
public class Recurring {

	@Id
	private String id;
	private String userId;
	private String title;
	private String description;
	private BigDecimal amount;
	private TransactionType type;
	private String categoryId;
	private String accountId;
	private Frequency frequency;
	private LocalDate startDate;
	private LocalDate endDate;
	private LocalDate nextDueDate;
	private LocalDate lastGeneratedDate;
	private RecurringStatus status;
	private Instant createdAt;
	private Instant updatedAt;
}
