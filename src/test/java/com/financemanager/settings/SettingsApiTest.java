package com.financemanager.settings;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SettingsApiTest extends AbstractApiTest {

	private static String settings(String profile, String theme, String currency) {
		return "{\"profile\":" + profile + ",\"appearance\":{\"theme\":\"" + theme + "\"},"
				+ "\"regional\":{\"currency\":\"" + currency + "\",\"dateFormat\":\"YYYY-MM-DD\",\"weekStartsOn\":0},"
				+ "\"notifications\":{\"billReminders\":true,\"overdueBills\":false,\"budgetWarnings\":true,"
				+ "\"goalReminders\":false,\"recurringReminders\":true},"
				+ "\"preferences\":{\"dashboardRange\":\"PREVIOUS_MONTH\",\"transactionSort\":\"highest\","
				+ "\"landingPage\":\"/budgets\",\"density\":\"compact\"}}";
	}

	private static final String PROFILE = "{\"fullName\":\" Asha Rao \",\"email\":\"asha@example.com\","
			+ "\"phone\":\"+91 98765 43210\",\"avatarUrl\":\"https://example.com/a.png\"}";

	@Test
	void defaultsAreReturnedUntilTheFirstSave() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(get("/api/settings"), token, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.profile.fullName").value("Test User"))
				.andExpect(jsonPath("$.profile.email").value("a@example.com"))
				.andExpect(jsonPath("$.profile.phone").value(""))
				.andExpect(jsonPath("$.appearance.theme").value("system"))
				.andExpect(jsonPath("$.regional.currency").value("INR"))
				.andExpect(jsonPath("$.regional.dateFormat").value("DD/MM/YYYY"))
				.andExpect(jsonPath("$.regional.weekStartsOn").value(1))
				.andExpect(jsonPath("$.notifications.billReminders").value(true))
				.andExpect(jsonPath("$.preferences.landingPage").value("/"))
				.andExpect(jsonPath("$.preferences.transactionSort").value("newest"));
		assertThat(settingsDocs).isEmpty();
	}

	@Test
	void saveReplacesTheSettingsAndTrimsTheProfile() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(put("/api/settings"), token, settings(PROFILE, "dark", "USD"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.profile.fullName").value("Asha Rao"))
				.andExpect(jsonPath("$.profile.phone").value("+91 98765 43210"))
				.andExpect(jsonPath("$.appearance.theme").value("dark"));
		send(put("/api/settings"), token, settings(PROFILE, "light", "EUR")).andExpect(status().isOk());

		assertThat(settingsDocs).hasSize(1);
		send(get("/api/settings"), token, null)
				.andExpect(jsonPath("$.appearance.theme").value("light"))
				.andExpect(jsonPath("$.regional.currency").value("EUR"))
				.andExpect(jsonPath("$.regional.weekStartsOn").value(0))
				.andExpect(jsonPath("$.notifications.overdueBills").value(false))
				.andExpect(jsonPath("$.preferences.dashboardRange").value("PREVIOUS_MONTH"))
				.andExpect(jsonPath("$.preferences.density").value("compact"));
	}

	@Test
	void settingsAreIsolatedPerUser() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		send(put("/api/settings"), alice, settings(PROFILE, "dark", "GBP")).andExpect(status().isOk());

		send(get("/api/settings"), bob, null)
				.andExpect(jsonPath("$.appearance.theme").value("system"))
				.andExpect(jsonPath("$.profile.email").value("bob@example.com"));
		send(get("/api/settings"), alice, null).andExpect(jsonPath("$.regional.currency").value("GBP"));
	}

	@Test
	void rejectsInvalidValues() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(put("/api/settings"), token, settings(PROFILE, "purple", "XYZ"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data['appearance.theme']").exists())
				.andExpect(jsonPath("$.data['regional.currency']").exists());
		send(put("/api/settings"), token, "{\"profile\":" + PROFILE + "}").andExpect(status().isBadRequest());

		String blankName = PROFILE.replace(" Asha Rao ", "  ");
		send(put("/api/settings"), token, settings(blankName, "dark", "INR"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Full name is required"));
		send(put("/api/settings"), token, settings(PROFILE.replace("asha@example.com", "nope"), "dark", "INR"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Enter a valid email address"));
		send(put("/api/settings"), token, settings(PROFILE.replace("+91 98765 43210", "12ab"), "dark", "INR"))
				.andExpect(status().isBadRequest());
		send(put("/api/settings"), token, settings(PROFILE.replace("+91 98765 43210", "123"), "dark", "INR"))
				.andExpect(status().isBadRequest());
		send(put("/api/settings"), token, settings(PROFILE.replace("https://example.com/a.png", "ftp://x/y.png"), "dark", "INR"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Enter a valid http(s) image URL"));
		assertThat(settingsDocs).isEmpty();
	}

	@Test
	void aFirstSaveThatRacesWithAnotherFirstSaveIsRetriedAsAnUpdate() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String userId = users.values().iterator().next().getId();
		// The first insert loses against a request that created the document a moment earlier (unique userId index).
		doAnswer(inv -> {
			UserSettings other = new UserSettings();
			other.setId("doc-1");
			other.setUserId(userId);
			other.setData(SettingsData.defaults("Other", "other@example.com"));
			settingsDocs.put("doc-1", other);
			throw new DuplicateKeyException("userId");
		}).doAnswer(inv -> {
			UserSettings saved = inv.getArgument(0);
			if (saved.getId() == null) {
				saved.setId("doc-2");
			}
			settingsDocs.put(saved.getId(), saved);
			return saved;
		}).when(settingsRepository).save(any(UserSettings.class));

		send(put("/api/settings"), token, settings(PROFILE, "dark", "USD"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.appearance.theme").value("dark"));

		assertThat(settingsDocs).hasSize(1);
		assertThat(settingsDocs.get("doc-1").getData().appearance().theme()).isEqualTo("dark");
		assertThat(settingsDocs.get("doc-1").getData().profile().fullName()).isEqualTo("Asha Rao");
	}

	@Test
	void settingsRequireAuthentication() throws Exception {
		mockMvc.perform(get("/api/settings")).andExpect(status().isUnauthorized());
	}
}
