package com.financemanager.settings;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface UserSettingsRepository extends MongoRepository<UserSettings, String> {

	Optional<UserSettings> findByUserId(String userId);
}
