package com.financemanager.goal;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface GoalContributionRepository extends MongoRepository<GoalContribution, String> {

	List<GoalContribution> findByUserId(String userId);

	List<GoalContribution> findByUserIdAndGoalId(String userId, String goalId);

	List<GoalContribution> findByUserIdAndAccountId(String userId, String accountId);

	Optional<GoalContribution> findByIdAndUserIdAndGoalId(String id, String userId, String goalId);

	boolean existsByUserIdAndAccountId(String userId, String accountId);

	boolean existsByUserIdAndRequestId(String userId, String requestId);

	void deleteByUserId(String userId);

	void deleteByUserIdAndGoalId(String userId, String goalId);
}
