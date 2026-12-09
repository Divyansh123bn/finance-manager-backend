package com.financemanager.recurring;

import com.financemanager.common.constants.ApiPaths;
import com.financemanager.transaction.TransactionResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping(ApiPaths.RECURRING)
public class RecurringController {

	public record ProcessResult(int created) {
	}

	private final RecurringService recurringService;

	public RecurringController(RecurringService recurringService) {
		this.recurringService = recurringService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public RecurringResponse create(Principal principal, @Valid @RequestBody RecurringRequest request) {
		return recurringService.create(principal.getName(), request);
	}

	@GetMapping
	public List<RecurringResponse> list(Principal principal) {
		return recurringService.list(principal.getName());
	}

	@GetMapping("/{id}")
	public RecurringResponse get(Principal principal, @PathVariable String id) {
		return recurringService.get(principal.getName(), id);
	}

	@PutMapping("/{id}")
	public RecurringResponse update(Principal principal, @PathVariable String id,
			@Valid @RequestBody RecurringRequest request) {
		return recurringService.update(principal.getName(), id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(Principal principal, @PathVariable String id) {
		recurringService.delete(principal.getName(), id);
	}

	@GetMapping("/{id}/history")
	public List<TransactionResponse> history(Principal principal, @PathVariable String id) {
		return recurringService.history(principal.getName(), id);
	}

	@PostMapping("/{id}/pause")
	public RecurringResponse pause(Principal principal, @PathVariable String id) {
		return recurringService.pause(principal.getName(), id);
	}

	@PostMapping("/{id}/resume")
	public RecurringResponse resume(Principal principal, @PathVariable String id) {
		return recurringService.resume(principal.getName(), id);
	}

	/** Generates the caller's due transactions now (the scheduler also does this periodically for everyone). */
	@PostMapping("/process")
	public ProcessResult process(Principal principal) {
		return new ProcessResult(recurringService.processDue(principal.getName()));
	}
}
