package com.financemanager.recurring;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface RecurringRepository extends MongoRepository<Recurring, String> {

	List<Recurring> findByUserId(String userId);

	Optional<Recurring> findByIdAndUserId(String id, String userId);

	boolean existsByUserIdAndCategoryId(String userId, String categoryId);

	void deleteByUserId(String userId);

	List<Recurring> findByUserIdAndStatusAndNextDueDateLessThanEqual(String userId, RecurringStatus status, LocalDate date);

	List<Recurring> findByStatusAndNextDueDateLessThanEqual(RecurringStatus status, LocalDate date);
}
