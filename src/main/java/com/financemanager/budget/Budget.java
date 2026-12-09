package com.financemanager.budget;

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
@CompoundIndex(name = "user_category_period", def = "{'userId': 1, 'categoryId': 1, 'period': 1, 'year': 1, 'month': 1}")
@Document(collection = "budgets")
public class Budget {

	@Id
	private String id;
	private String userId;
	private String name;
	private String categoryId;
	private BigDecimal amount;
	private BudgetPeriod period;
	private Integer month;
	private Integer year;
	private LocalDate startDate;
	private LocalDate endDate;
	private int alertThreshold;
	private Instant createdAt;
	private Instant updatedAt;
}
