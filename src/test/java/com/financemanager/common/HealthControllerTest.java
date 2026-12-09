package com.financemanager.common;

import com.financemanager.common.health.HealthController;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HealthControllerTest {

	private final MongoTemplate mongoTemplate = mock(MongoTemplate.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new HealthController(mongoTemplate)).build();

	@Test
	void returnsUpWhenMongoRespondsToPing() throws Exception {
		when(mongoTemplate.executeCommand(any(Document.class))).thenReturn(new Document("ok", 1.0));

		mockMvc.perform(get("/api/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.status").value("UP"))
				.andExpect(jsonPath("$.data.mongodb").value("UP"))
				.andExpect(jsonPath("$.timestamp").exists());
	}

	@Test
	void returns503WhenMongoIsUnavailable() throws Exception {
		when(mongoTemplate.executeCommand(any(Document.class))).thenThrow(new IllegalStateException("down"));

		mockMvc.perform(get("/api/health"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data.status").value("DEGRADED"))
				.andExpect(jsonPath("$.data.mongodb").value("DOWN"));
	}
}
