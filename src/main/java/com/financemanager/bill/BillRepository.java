package com.financemanager.bill;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface BillRepository extends MongoRepository<Bill, String>, BillRepositoryCustom {

	List<Bill> findByUserId(String userId);

	Optional<Bill> findByIdAndUserId(String id, String userId);

	boolean existsByUserIdAndCategoryId(String userId, String categoryId);

	void deleteByUserId(String userId);
}
