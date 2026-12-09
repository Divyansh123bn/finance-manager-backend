package com.financemanager.account;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@Document(collection = "accounts")
public class Account {

	@Id
	private String id;
	@Indexed
	private String userId;
	private String name;
	private AccountType type;
	private BigDecimal openingBalance;
	private String currency;
	private String description;
	private boolean active;
	private Instant createdAt;
	private Instant updatedAt;
}
