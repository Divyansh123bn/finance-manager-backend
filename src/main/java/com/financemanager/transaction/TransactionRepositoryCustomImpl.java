package com.financemanager.transaction;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;

public class TransactionRepositoryCustomImpl implements TransactionRepositoryCustom {

	private final MongoTemplate mongoTemplate;

	public TransactionRepositoryCustomImpl(MongoTemplate mongoTemplate) {
		this.mongoTemplate = mongoTemplate;
	}

	@Override
	public List<Transaction> search(String userId, TransactionFilter filter) {
		Criteria criteria = Criteria.where("userId").is(userId);
		if (filter.type() != null) {
			criteria.and("type").is(filter.type());
		}
		if (filter.accountId() != null) {
			criteria.and("accountId").is(filter.accountId());
		}
		if (filter.categoryId() != null) {
			criteria.and("categoryId").is(filter.categoryId());
		}
		if (filter.dateFrom() != null || filter.dateTo() != null) {
			Criteria date = criteria.and("date");
			if (filter.dateFrom() != null) {
				date.gte(filter.dateFrom());
			}
			if (filter.dateTo() != null) {
				date.lte(filter.dateTo());
			}
		}
		Query query = Query.query(criteria).with(Sort.by(Sort.Direction.DESC, "date", "createdAt"));
		return mongoTemplate.find(query, Transaction.class);
	}
}
