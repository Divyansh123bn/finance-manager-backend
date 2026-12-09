package com.financemanager.budget;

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
@RequestMapping(ApiPaths.BUDGETS)
public class BudgetController {

	private final BudgetService budgetService;

	public BudgetController(BudgetService budgetService) {
		this.budgetService = budgetService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public BudgetResponse create(Principal principal, @Valid @RequestBody BudgetRequest request) {
		return budgetService.create(principal.getName(), request);
	}

	@GetMapping
	public List<BudgetResponse> list(Principal principal) {
		return budgetService.list(principal.getName());
	}

	@GetMapping("/{id}")
	public BudgetResponse get(Principal principal, @PathVariable String id) {
		return budgetService.get(principal.getName(), id);
	}

	@PutMapping("/{id}")
	public BudgetResponse update(Principal principal, @PathVariable String id, @Valid @RequestBody BudgetRequest request) {
		return budgetService.update(principal.getName(), id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(Principal principal, @PathVariable String id) {
		budgetService.delete(principal.getName(), id);
	}
}
