package com.financemanager.data;

import com.financemanager.common.constants.ApiPaths;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping(ApiPaths.DATA)
public class DataController {

	private final DataService dataService;

	public DataController(DataService dataService) {
		this.dataService = dataService;
	}

	@GetMapping("/export")
	public BackupFile export(Principal principal) {
		return dataService.export(principal.getName());
	}

	@PostMapping("/import")
	public BackupFile.ImportResult importData(Principal principal, @RequestBody BackupFile file) {
		return dataService.importData(principal.getName(), file);
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void clear(Principal principal) {
		dataService.clear(principal.getName());
	}
}
