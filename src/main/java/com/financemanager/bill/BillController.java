package com.financemanager.bill;

import com.financemanager.common.constants.ApiPaths;
import com.financemanager.transaction.TransactionResponse;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping(ApiPaths.BILLS)
public class BillController {

	private final BillService billService;

	public BillController(BillService billService) {
		this.billService = billService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public BillResponse create(Principal principal, @Valid @RequestBody BillRequest request) {
		return billService.create(principal.getName(), request);
	}

	@GetMapping
	public List<BillResponse> list(Principal principal) {
		return billService.list(principal.getName());
	}

	@GetMapping("/upcoming")
	public List<BillResponse> upcoming(Principal principal) {
		return billService.upcoming(principal.getName());
	}

	@GetMapping("/overdue")
	public List<BillResponse> overdue(Principal principal) {
		return billService.overdue(principal.getName());
	}

	@GetMapping("/{id}")
	public BillResponse get(Principal principal, @PathVariable String id) {
		return billService.get(principal.getName(), id);
	}

	@PutMapping("/{id}")
	public BillResponse update(Principal principal, @PathVariable String id, @Valid @RequestBody BillRequest request) {
		return billService.update(principal.getName(), id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(Principal principal, @PathVariable String id) {
		billService.delete(principal.getName(), id);
	}

	@PostMapping("/{id}/pay")
	public BillResponse pay(Principal principal, @PathVariable String id,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDate) {
		return billService.pay(principal.getName(), id, dueDate);
	}

	@GetMapping("/{id}/payments")
	public List<TransactionResponse> payments(Principal principal, @PathVariable String id) {
		return billService.payments(principal.getName(), id);
	}
}
