package com.financemanager.category;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends MongoRepository<Category, String> {

	List<Category> findByUserId(String userId);

	Optional<Category> findByIdAndUserId(String id, String userId);

	void deleteByUserId(String userId);
}
