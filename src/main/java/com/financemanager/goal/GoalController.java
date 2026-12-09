package com.financemanager.goal;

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
@RequestMapping(ApiPaths.GOALS)
public class GoalController {

	private final GoalService goalService;

	public GoalController(GoalService goalService) {
		this.goalService = goalService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public GoalResponse create(Principal principal, @Valid @RequestBody GoalRequest request) {
		return goalService.create(principal.getName(), request);
	}

	@GetMapping
	public List<GoalResponse> list(Principal principal) {
		return goalService.list(principal.getName());
	}

	@GetMapping("/{id}")
	public GoalResponse get(Principal principal, @PathVariable String id) {
		return goalService.get(principal.getName(), id);
	}

	@PutMapping("/{id}")
	public GoalResponse update(Principal principal, @PathVariable String id, @Valid @RequestBody GoalRequest request) {
		return goalService.update(principal.getName(), id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(Principal principal, @PathVariable String id) {
		goalService.delete(principal.getName(), id);
	}

	@PutMapping("/{id}/status")
	public GoalResponse setStatus(Principal principal, @PathVariable String id,
			@Valid @RequestBody GoalStatusRequest request) {
		return goalService.setStatus(principal.getName(), id, request.status());
	}

	@PostMapping("/{id}/contributions")
	@ResponseStatus(HttpStatus.CREATED)
	public ContributionResponse addEntry(Principal principal, @PathVariable String id,
			@Valid @RequestBody ContributionRequest request) {
		return goalService.addEntry(principal.getName(), id, request);
	}

	@GetMapping("/contributions")
	public List<ContributionResponse> listAllEntries(Principal principal) {
		return goalService.listAllEntries(principal.getName());
	}

	@PutMapping("/{id}/contributions/{entryId}")
	public ContributionResponse updateEntry(Principal principal, @PathVariable String id,
			@PathVariable String entryId, @Valid @RequestBody ContributionRequest request) {
		return goalService.updateEntry(principal.getName(), id, entryId, request);
	}

	@GetMapping("/{id}/contributions")
	public List<ContributionResponse> listEntries(Principal principal, @PathVariable String id) {
		return goalService.listEntries(principal.getName(), id);
	}

	@DeleteMapping("/{id}/contributions/{entryId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void removeEntry(Principal principal, @PathVariable String id, @PathVariable String entryId) {
		goalService.removeEntry(principal.getName(), id, entryId);
	}
}
