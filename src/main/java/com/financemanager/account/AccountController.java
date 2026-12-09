package com.financemanager.account;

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
@RequestMapping(ApiPaths.ACCOUNTS)
public class AccountController {

	private final AccountService accountService;

	public AccountController(AccountService accountService) {
		this.accountService = accountService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public AccountResponse create(Principal principal, @Valid @RequestBody AccountRequest request) {
		return accountService.create(principal.getName(), request);
	}

	@GetMapping
	public List<AccountResponse> list(Principal principal) {
		return accountService.list(principal.getName());
	}

	@GetMapping("/{id}")
	public AccountResponse get(Principal principal, @PathVariable String id) {
		return accountService.get(principal.getName(), id);
	}

	@PutMapping("/{id}")
	public AccountResponse update(Principal principal, @PathVariable String id,
			@Valid @RequestBody AccountRequest request) {
		return accountService.update(principal.getName(), id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(Principal principal, @PathVariable String id) {
		accountService.delete(principal.getName(), id);
	}
}
