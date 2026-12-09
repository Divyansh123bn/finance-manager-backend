package com.financemanager.settings;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** One document per user. */
@Getter
@Setter
@Document(collection = "user_settings")
public class UserSettings {

	@Id
	private String id;
	@Indexed(unique = true)
	private String userId;
	private SettingsData data;
	private Instant createdAt;
	private Instant updatedAt;
}
