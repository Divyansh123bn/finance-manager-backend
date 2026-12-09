package com.financemanager.transfer;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface TransferRepository extends MongoRepository<Transfer, String> {

	List<Transfer> findByUserId(String userId);

	Optional<Transfer> findByIdAndUserId(String id, String userId);

	boolean existsByUserIdAndFromAccountId(String userId, String accountId);

	boolean existsByUserIdAndToAccountId(String userId, String accountId);

	void deleteByUserId(String userId);
}
