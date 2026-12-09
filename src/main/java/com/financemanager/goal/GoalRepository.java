package com.financemanager.goal;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface GoalRepository extends MongoRepository<Goal, String> {

	List<Goal> findByUserId(String userId);

	Optional<Goal> findByIdAndUserId(String id, String userId);

	void deleteByUserId(String userId);
}
