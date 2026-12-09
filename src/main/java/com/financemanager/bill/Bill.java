package com.financemanager.bill;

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
@CompoundIndex(name = "user_due_date", def = "{'userId': 1, 'dueDate': 1}")
@Document(collection = "bills")
public class Bill {

	@Id
	private String id;
	private String userId;
	private String name;
	private BigDecimal amount;
	private String categoryId;
	private String accountId;
	/** Due date of the current cycle. */
	private LocalDate dueDate;
	/** Schedule anchor: later due dates are computed from it. */
	private LocalDate startDate;
	private BillFrequency frequency;
	private String notes;
	private BillPaymentState status;
	private LocalDate paidDate;
	private Instant createdAt;
	private Instant updatedAt;
}
