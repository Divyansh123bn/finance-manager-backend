package com.financemanager.transfer;

import com.financemanager.common.constants.ApiPaths;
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
@RequestMapping(ApiPaths.TRANSFERS)
public class TransferController {

	private final TransferService transferService;

	public TransferController(TransferService transferService) {
		this.transferService = transferService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public TransferResponse create(Principal principal, @Valid @RequestBody TransferRequest request) {
		return transferService.create(principal.getName(), request);
	}

	@GetMapping
	public List<TransferResponse> list(Principal principal) {
		return transferService.list(principal.getName());
	}

	@GetMapping("/{id}")
	public TransferResponse get(Principal principal, @PathVariable String id) {
		return transferService.get(principal.getName(), id);
	}

	@PutMapping("/{id}")
	public TransferResponse update(Principal principal, @PathVariable String id,
			@Valid @RequestBody TransferRequest request) {
		return transferService.update(principal.getName(), id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(Principal principal, @PathVariable String id) {
		transferService.delete(principal.getName(), id);
	}
}
