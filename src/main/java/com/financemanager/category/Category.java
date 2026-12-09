package com.financemanager.category;

import com.financemanager.transaction.TransactionType;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Getter
@Setter
@Document(collection = "categories")
public class Category {

	@Id
	private String id;
	@Indexed
	private String userId;
	private String name;
	private TransactionType type;
	private String color;
	private Instant createdAt;
	private Instant updatedAt;
}
