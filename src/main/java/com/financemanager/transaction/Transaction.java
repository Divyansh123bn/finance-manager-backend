package com.financemanager.transaction;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@CompoundIndex(name = "user_source_key", def = "{'userId': 1, 'sourceKey': 1}", unique = true,
		partialFilter = "{'sourceKey': {'$type': 'string'}}")
@Document(collection = "transactions")
public class Transaction {

	@Id
	private String id;
	@Indexed
	private String userId;
	private String title;
	private BigDecimal amount;
	private TransactionType type;
	private String categoryId;
	private String accountId;
	private LocalDate date;
	private String description;
	private TransactionStatus status;
	/** Idempotency key of generated transactions: "recurring:<id>:<date>" or "bill:<id>:<dueDate>". */
	private String sourceKey;
	private Instant createdAt;
	private Instant updatedAt;
}
