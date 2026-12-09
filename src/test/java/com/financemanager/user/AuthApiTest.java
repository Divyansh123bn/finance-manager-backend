package com.financemanager.user;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthApiTest extends AbstractApiTest {

	private static final String REGISTER = "{\"name\":\"Asha\",\"email\":\"Asha@Example.com\",\"password\":\"password123\"}";

	private void register(String json) throws Exception {
		mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	void registerCreatesUserWithoutExposingPassword() throws Exception {
		mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(REGISTER))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.accessToken").isNotEmpty())
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.user.email").value("asha@example.com"))
				.andExpect(jsonPath("$.user.id").isNotEmpty())
				.andExpect(content().string(not(containsString("password"))));

		User stored = users.values().iterator().next();
		assertThat(stored.getPasswordHash()).startsWith("$2").isNotEqualTo("password123");
	}

	@Test
	void duplicateEmailIsRejectedCaseInsensitively() throws Exception {
		register(REGISTER);

		mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
						.content(REGISTER.replace("Asha@Example.com", "ASHA@example.com")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.message").value("Email is already registered"));
	}

	@Test
	void registrationValidatesInput() throws Exception {
		mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"\",\"email\":\"not-an-email\",\"password\":\"short\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.name").exists())
				.andExpect(jsonPath("$.data.email").exists())
				.andExpect(jsonPath("$.data.password").exists());
	}

	@Test
	void loginReturnsTokenForValidCredentials() throws Exception {
		register(REGISTER);

		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"asha@example.com\",\"password\":\"password123\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty())
				.andExpect(jsonPath("$.user.name").value("Asha"));
	}

	@Test
	void wrongPasswordAndUnknownEmailGetTheSame401() throws Exception {
		register(REGISTER);

		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"asha@example.com\",\"password\":\"wrong-password\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value("Invalid email or password"));

		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"nobody@example.com\",\"password\":\"password123\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value("Invalid email or password"));
	}

	@Test
	void loginValidatesInput() throws Exception {
		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.email").exists());
	}
}
