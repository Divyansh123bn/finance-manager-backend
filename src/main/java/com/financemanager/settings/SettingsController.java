package com.financemanager.settings;

import com.financemanager.common.constants.ApiPaths;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping(ApiPaths.SETTINGS)
public class SettingsController {

	private final SettingsService settingsService;

	public SettingsController(SettingsService settingsService) {
		this.settingsService = settingsService;
	}

	@GetMapping
	public SettingsData get(Principal principal) {
		return settingsService.get(principal.getName());
	}

	@PutMapping
	public SettingsData update(Principal principal, @Valid @RequestBody SettingsData request) {
		return settingsService.update(principal.getName(), request);
	}
}
