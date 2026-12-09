package com.financemanager.config;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CorsApiTest extends AbstractApiTest {

	private static final String VITE = "http://localhost:5173";

	@Test
	void preflightFromTheViteOriginIsAllowedWithoutAuthentication() throws Exception {
		mockMvc.perform(options("/api/transactions")
						.header("Origin", VITE)
						.header("Access-Control-Request-Method", "POST")
						.header("Access-Control-Request-Headers", "authorization,content-type"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", VITE))
				.andExpect(header().string("Access-Control-Allow-Headers", org.hamcrest.Matchers.equalToIgnoringCase("authorization, content-type")))
				.andExpect(header().exists("Access-Control-Allow-Methods"));
	}

	@Test
	void otherOriginsAreRejected() throws Exception {
		mockMvc.perform(options("/api/transactions")
						.header("Origin", "http://evil.example")
						.header("Access-Control-Request-Method", "GET"))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/health").header("Origin", "http://evil.example"))
				.andExpect(status().isForbidden());
	}

	@Test
	void actualRequestsFromTheViteOriginStillNeedAToken() throws Exception {
		mockMvc.perform(get("/api/accounts").header("Origin", VITE))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("Access-Control-Allow-Origin", VITE));

		String token = registerAndGetToken("a@example.com");
		mockMvc.perform(get("/api/accounts").header("Origin", VITE).header("Authorization", "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", VITE));
	}
}
