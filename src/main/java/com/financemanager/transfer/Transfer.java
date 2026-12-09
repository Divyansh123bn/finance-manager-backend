package com.financemanager.transfer;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Money moved between two of the user's accounts. Never counted as income or an expense. */
@Getter
@Setter
@Document(collection = "transfers")
public class Transfer {

	@Id
	private String id;
	@Indexed
	private String userId;
	private String fromAccountId;
	private String toAccountId;
	private BigDecimal amount;
	private LocalDate date;
	private String description;
	private Instant createdAt;
	private Instant updatedAt;
}
