package com.financemanager.config;

import com.financemanager.AbstractApiTest;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityApiTest extends AbstractApiTest {

	@Autowired
	private JwtEncoder jwtEncoder;

	private String token(JwtEncoder encoder, Instant issuedAt, Instant expiresAt) {
		JwtClaimsSet claims = JwtClaimsSet.builder().subject("user-1").issuedAt(issuedAt).expiresAt(expiresAt).build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
				.getTokenValue();
	}

	@Test
	void protectedEndpointsRejectMissingToken() throws Exception {
		mockMvc.perform(get("/api/accounts"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.success").value(false));
		mockMvc.perform(get("/api/transactions")).andExpect(status().isUnauthorized());
	}

	@Test
	void everyFinancialEndpointRequiresAuthentication() throws Exception {
		for (String path : new String[] {"/api/budgets", "/api/budgets/x", "/api/recurring", "/api/recurring/x",
				"/api/bills", "/api/bills/upcoming", "/api/bills/overdue", "/api/bills/x/payments", "/api/goals",
				"/api/goals/x", "/api/goals/x/contributions", "/api/goals/contributions", "/api/categories",
				"/api/categories/x", "/api/transfers", "/api/transfers/x", "/api/accounts", "/api/transactions", "/api/settings",
				"/api/data/export", "/api/recurring/x/history"}) {
			mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
		}
		for (String path : new String[] {"/api/settings", "/api/goals/x/contributions/y", "/api/transfers/x", "/api/categories/x"}) {
			mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(path)
					.contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
		}
		for (String path : new String[] {"/api/data", "/api/transfers/x", "/api/categories/x"}) {
			mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(path))
					.andExpect(status().isUnauthorized());
		}
		for (String path : new String[] {"/api/budgets", "/api/recurring", "/api/recurring/process", "/api/bills",
				"/api/bills/x/pay", "/api/goals", "/api/goals/x/contributions", "/api/categories", "/api/transfers",
				"/api/data/import", "/api/recurring/x/pause", "/api/recurring/x/resume"}) {
			mockMvc.perform(post(path).contentType("application/json").content("{}"))
					.andExpect(status().isUnauthorized());
		}
	}

	@Test
	void healthIsPublic() throws Exception {
		int status = mockMvc.perform(get("/api/health")).andReturn().getResponse().getStatus();
		org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403);
	}

	@Test
	void validTokenIsAccepted() throws Exception {
		Instant now = Instant.now();
		mockMvc.perform(bearer(get("/api/accounts"), token(jwtEncoder, now, now.plusSeconds(300))))
				.andExpect(status().isOk());
	}

	@Test
	void expiredTokenIsRejected() throws Exception {
		Instant now = Instant.now();
		String expired = token(jwtEncoder, now.minusSeconds(600), now.minusSeconds(5));
		mockMvc.perform(bearer(get("/api/accounts"), expired)).andExpect(status().isUnauthorized());
	}

	@Test
	void malformedTokenIsRejected() throws Exception {
		mockMvc.perform(bearer(get("/api/accounts"), "not.a.jwt")).andExpect(status().isUnauthorized());
	}

	@Test
	void tokenSignedWithAnotherSecretIsRejected() throws Exception {
		JwtEncoder other = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(
				"another-secret-another-secret-12345678".getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
		Instant now = Instant.now();
		mockMvc.perform(bearer(get("/api/accounts"), token(other, now, now.plusSeconds(300))))
				.andExpect(status().isUnauthorized());
	}
}
