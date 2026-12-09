package com.financemanager.transfer;

import com.financemanager.account.Account;
import com.financemanager.account.AccountBalanceService;
import com.financemanager.account.AccountService;
import com.financemanager.common.exception.InvalidRequestException;
import com.financemanager.common.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Transfers move money between two of the user's active accounts. The amount may not exceed the source balance
 * (same rule as the frontend); removing a transfer is always allowed.
 */
@Service
public class TransferService {

	private final TransferRepository transferRepository;
	private final AccountService accountService;
	private final AccountBalanceService balanceService;

	public TransferService(TransferRepository transferRepository, AccountService accountService,
			AccountBalanceService balanceService) {
		this.transferRepository = transferRepository;
		this.accountService = accountService;
		this.balanceService = balanceService;
	}

	public TransferResponse create(String userId, TransferRequest request) {
		validate(userId, request, null);
		Transfer transfer = new Transfer();
		transfer.setUserId(userId);
		transfer.setCreatedAt(Instant.now());
		apply(transfer, request);
		return TransferResponse.from(transferRepository.save(transfer));
	}

	public List<TransferResponse> list(String userId) {
		return transferRepository.findByUserId(userId).stream()
				.sorted(Comparator.comparing(Transfer::getDate).thenComparing(Transfer::getCreatedAt).reversed())
				.map(TransferResponse::from).toList();
	}

	public TransferResponse get(String userId, String id) {
		return TransferResponse.from(findOwned(userId, id));
	}

	public TransferResponse update(String userId, String id, TransferRequest request) {
		Transfer transfer = findOwned(userId, id);
		validate(userId, request, id);
		apply(transfer, request);
		return TransferResponse.from(transferRepository.save(transfer));
	}

	public void delete(String userId, String id) {
		transferRepository.delete(findOwned(userId, id));
	}

	/** excludeTransferId: when editing, the transfer's own current effect is left out of the source balance. */
	private void validate(String userId, TransferRequest request, String excludeTransferId) {
		if (request.fromAccountId().equals(request.toAccountId())) {
			throw new InvalidRequestException("Source and destination must be different");
		}
		Account from = accountService.requireActive(userId, request.fromAccountId());
		accountService.requireActive(userId, request.toAccountId());
		var available = balanceService.balance(userId, from, excludeTransferId);
		if (request.amount().compareTo(available) > 0) {
			throw new InvalidRequestException("Insufficient balance. Available: " + available.toPlainString());
		}
	}

	private void apply(Transfer transfer, TransferRequest request) {
		transfer.setFromAccountId(request.fromAccountId());
		transfer.setToAccountId(request.toAccountId());
		transfer.setAmount(request.amount());
		transfer.setDate(request.date());
		transfer.setDescription(request.description() == null ? "" : request.description().trim());
		transfer.setUpdatedAt(Instant.now());
	}

	private Transfer findOwned(String userId, String id) {
		return transferRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new ResourceNotFoundException("Transfer not found"));
	}
}
