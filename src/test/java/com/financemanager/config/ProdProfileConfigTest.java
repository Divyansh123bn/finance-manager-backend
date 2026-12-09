package com.financemanager.config;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the production profile: required values must stay free of defaults (so a missing secret stops the start-up
 * instead of silently falling back), and the hardening settings must stay in place.
 */
class ProdProfileConfigTest {

	private static final Properties PROD = load("application-prod.properties");
	private static final Properties BASE = load("application.properties");

	private static Properties load(String name) {
		try {
			return PropertiesLoaderUtils.loadProperties(new ClassPathResource(name));
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@Test
	void requiredValuesHaveNoFallback() {
		assertThat(PROD.getProperty("spring.mongodb.uri")).isEqualTo("${MONGODB_URI}");
		assertThat(PROD.getProperty("app.jwt.secret")).isEqualTo("${JWT_SECRET}");
		assertThat(PROD.getProperty("app.cors.allowed-origins")).isEqualTo("${CORS_ALLOWED_ORIGINS}");
		// The development defaults (empty URI, random JWT key, localhost origins) still exist only in the base file.
		assertThat(BASE.getProperty("app.jwt.secret")).contains("JWT_SECRET:");
		assertThat(BASE.getProperty("app.cors.allowed-origins")).contains("localhost");
	}

	@Test
	void listensOnRendersPortBehindAProxyAndShutsDownGracefully() {
		assertThat(PROD.getProperty("server.port")).isEqualTo("${PORT:10000}");
		assertThat(PROD.getProperty("server.forward-headers-strategy")).isEqualTo("framework");
		assertThat(PROD.getProperty("server.shutdown")).isEqualTo("graceful");
		assertThat(PROD.getProperty("spring.lifecycle.timeout-per-shutdown-phase")).isNotBlank();
	}

	@Test
	void exposesOnlyTheHealthEndpointWithoutDetails() {
		assertThat(PROD.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health");
		assertThat(PROD.getProperty("management.endpoint.health.show-details")).isEqualTo("never");
	}

	@Test
	void errorsNeverLeakInternals() {
		for (String key : new String[] {"stacktrace", "message", "binding-errors"}) {
			assertThat(PROD.getProperty("server.error.include-" + key)).as(key).isEqualTo("never");
		}
		assertThat(PROD.getProperty("server.error.include-exception")).isEqualTo("false");
		assertThat(PROD.getProperty("server.error.whitelabel.enabled")).isEqualTo("false");
	}

	@Test
	void noDebugLoggingIsEnabled() {
		assertThat(PROD.getProperty("logging.level.root")).isEqualTo("INFO");
		PROD.stringPropertyNames().stream().filter(k -> k.startsWith("logging.level."))
				.forEach(k -> assertThat(PROD.getProperty(k)).as(k).isNotIn("DEBUG", "TRACE"));
		assertThat(PROD.stringPropertyNames()).noneMatch(k -> k.contains("devtools") || k.startsWith("debug"));
	}
}
