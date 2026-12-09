package com.financemanager.common;

import com.financemanager.common.exception.DuplicateResourceException;
import com.financemanager.common.exception.GlobalExceptionHandler;
import com.financemanager.common.exception.ResourceNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
			.setControllerAdvice(new GlobalExceptionHandler()).build();

	@Test
	void notFoundReturns404() throws Exception {
		mockMvc.perform(get("/test/not-found"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.message").value("Item 1 not found"));
	}

	@Test
	void duplicateReturns409() throws Exception {
		mockMvc.perform(get("/test/duplicate"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Item exists"));
	}

	@Test
	void unexpectedErrorReturns500WithoutInternals() throws Exception {
		mockMvc.perform(get("/test/boom"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.message").value("An unexpected error occurred"))
				.andExpect(jsonPath("$.data").doesNotExist());
	}

	@Test
	void validationErrorsReturn400WithFieldDetails() throws Exception {
		mockMvc.perform(post("/test/validate").contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"\",\"amount\":-1}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.data.name").exists())
				.andExpect(jsonPath("$.data.amount").exists());
	}

	@Test
	void malformedBodyReturns400() throws Exception {
		mockMvc.perform(post("/test/validate").contentType(MediaType.APPLICATION_JSON).content("{bad"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Malformed or unreadable request body"));
	}

	record Payload(@NotBlank String name, @Positive int amount) {
	}

	@RestController
	static class TestController {

		@GetMapping("/test/not-found")
		void notFound() {
			throw new ResourceNotFoundException("Item 1 not found");
		}

		@GetMapping("/test/duplicate")
		void duplicate() {
			throw new DuplicateResourceException("Item exists");
		}

		@GetMapping("/test/boom")
		void boom() {
			throw new IllegalStateException("secret internal detail");
		}

		@PostMapping("/test/validate")
		void validate(@Valid @RequestBody Payload payload) {
		}
	}
}
