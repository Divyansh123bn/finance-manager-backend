package com.financemanager.user;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Getter
@Setter
@Document(collection = "users")
public class User {

	@Id
	private String id;
	private String name;
	@Indexed(unique = true)
	private String email;
	private String passwordHash;
	private Instant createdAt;
	private Instant updatedAt;
}
