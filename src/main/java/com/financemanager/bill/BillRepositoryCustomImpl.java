package com.financemanager.bill;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;
import java.time.LocalDate;

public class BillRepositoryCustomImpl implements BillRepositoryCustom {

	private final MongoTemplate mongoTemplate;

	public BillRepositoryCustomImpl(MongoTemplate mongoTemplate) {
		this.mongoTemplate = mongoTemplate;
	}

	@Override
	public boolean applyPayment(String id, String userId, LocalDate paidDueDate, LocalDate newDueDate,
			LocalDate paidDate) {
		Query query = Query.query(Criteria.where("id").is(id).and("userId").is(userId)
				.and("status").is(BillPaymentState.PENDING).and("dueDate").is(paidDueDate));
		Update update = new Update().set("updatedAt", Instant.now());
		if (newDueDate != null) {
			update.set("dueDate", newDueDate);
		} else {
			update.set("status", BillPaymentState.PAID).set("paidDate", paidDate);
		}
		return mongoTemplate.updateFirst(query, update, Bill.class).getModifiedCount() == 1;
	}
}
