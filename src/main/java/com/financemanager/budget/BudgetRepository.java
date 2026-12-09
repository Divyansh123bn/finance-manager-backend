package com.financemanager.budget;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface BudgetRepository extends MongoRepository<Budget, String> {

	List<Budget> findByUserId(String userId);

	Optional<Budget> findByIdAndUserId(String id, String userId);

	boolean existsByUserIdAndCategoryId(String userId, String categoryId);

	void deleteByUserId(String userId);
}
