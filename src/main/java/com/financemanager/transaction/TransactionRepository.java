package com.financemanager.transaction;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface TransactionRepository extends MongoRepository<Transaction, String>, TransactionRepositoryCustom {

	Optional<Transaction> findByIdAndUserId(String id, String userId);

	boolean existsByUserIdAndAccountId(String userId, String accountId);

	boolean existsByUserIdAndSourceKey(String userId, String sourceKey);

	List<Transaction> findByUserIdAndSourceKeyStartingWith(String userId, String sourceKeyPrefix);

	boolean existsByUserIdAndCategoryId(String userId, String categoryId);

	void deleteByUserId(String userId);
}
