package com.financemanager.category;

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
@RequestMapping(ApiPaths.CATEGORIES)
public class CategoryController {

	private final CategoryService categoryService;

	public CategoryController(CategoryService categoryService) {
		this.categoryService = categoryService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public CategoryResponse create(Principal principal, @Valid @RequestBody CategoryRequest request) {
		return categoryService.create(principal.getName(), request);
	}

	@GetMapping
	public List<CategoryResponse> list(Principal principal) {
		return categoryService.list(principal.getName());
	}

	@GetMapping("/{id}")
	public CategoryResponse get(Principal principal, @PathVariable String id) {
		return categoryService.get(principal.getName(), id);
	}

	@PutMapping("/{id}")
	public CategoryResponse update(Principal principal, @PathVariable String id,
			@Valid @RequestBody CategoryRequest request) {
		return categoryService.update(principal.getName(), id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(Principal principal, @PathVariable String id) {
		categoryService.delete(principal.getName(), id);
	}
}
