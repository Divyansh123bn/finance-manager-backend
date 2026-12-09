package com.financemanager.common.health;

import com.financemanager.common.constants.ApiPaths;
import com.financemanager.common.response.ApiResponse;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
public class HealthController {

	private static final Logger log = LoggerFactory.getLogger(HealthController.class);

	private final MongoTemplate mongoTemplate;

	public HealthController(MongoTemplate mongoTemplate) {
		this.mongoTemplate = mongoTemplate;
	}

	@GetMapping(ApiPaths.HEALTH)
	public ResponseEntity<ApiResponse<Map<String, String>>> health() {
		if (isMongoUp()) {
			return ResponseEntity.ok(ApiResponse.success("Service is healthy",
					Map.of("status", "UP", "mongodb", "UP")));
		}
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new ApiResponse<>(false,
				"MongoDB is unavailable", Map.of("status", "DEGRADED", "mongodb", "DOWN"), Instant.now()));
	}

	private boolean isMongoUp() {
		try {
			mongoTemplate.executeCommand(new Document("ping", 1));
			return true;
		} catch (Exception ex) {
			log.warn("MongoDB health check failed: {}", ex.getClass().getSimpleName());
			return false;
		}
	}
}
