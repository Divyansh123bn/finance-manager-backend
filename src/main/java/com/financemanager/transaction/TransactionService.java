package com.financemanager.transaction;

import com.financemanager.account.AccountRepository;
import com.financemanager.category.CategoryService;
import com.financemanager.common.exception.InvalidRequestException;
import com.financemanager.common.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
public class TransactionService {

	private final TransactionRepository transactionRepository;
	private final AccountRepository accountRepository;
	private final CategoryService categoryService;

	public TransactionService(TransactionRepository transactionRepository, AccountRepository accountRepository,
			CategoryService categoryService) {
		this.categoryService = categoryService;
		this.transactionRepository = transactionRepository;
		this.accountRepository = accountRepository;
	}

	public TransactionResponse create(String userId, TransactionRequest request) {
		assertAccountOwned(userId, request.accountId());
		categoryService.require(userId, request.categoryId(), request.type());
		Transaction transaction = new Transaction();
		transaction.setUserId(userId);
		transaction.setCreatedAt(Instant.now());
		transaction.setStatus(request.status() == null ? TransactionStatus.COMPLETED : request.status());
		apply(transaction, request);
		return TransactionResponse.from(transactionRepository.save(transaction));
	}

	public List<TransactionResponse> list(String userId, TransactionFilter filter) {
		if (filter.dateFrom() != null && filter.dateTo() != null && filter.dateFrom().isAfter(filter.dateTo())) {
			throw new InvalidRequestException("dateFrom must not be after dateTo");
		}
		return transactionRepository.search(userId, filter).stream().map(TransactionResponse::from).toList();
	}

	public TransactionResponse get(String userId, String id) {
		return TransactionResponse.from(findOwned(userId, id));
	}

	public TransactionResponse update(String userId, String id, TransactionRequest request) {
		Transaction transaction = findOwned(userId, id);
		assertAccountOwned(userId, request.accountId());
		categoryService.require(userId, request.categoryId(), request.type());
		if (request.status() != null) {
			transaction.setStatus(request.status());
		}
		apply(transaction, request);
		return TransactionResponse.from(transactionRepository.save(transaction));
	}

	public void delete(String userId, String id) {
		transactionRepository.delete(findOwned(userId, id));
	}

	private Transaction findOwned(String userId, String id) {
		return transactionRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new ResourceNotFoundException("Transaction not found"));
	}

	private void assertAccountOwned(String userId, String accountId) {
		accountRepository.findByIdAndUserId(accountId, userId)
				.orElseThrow(() -> new ResourceNotFoundException("Account not found"));
	}

	private void apply(Transaction transaction, TransactionRequest request) {
		transaction.setType(request.type());
		transaction.setTitle(request.title().trim());
		transaction.setAmount(request.amount());
		transaction.setCategoryId(request.categoryId());
		transaction.setAccountId(request.accountId());
		transaction.setDate(request.date());
		transaction.setDescription(request.description() == null ? "" : request.description().trim());
		transaction.setUpdatedAt(Instant.now());
	}
}
