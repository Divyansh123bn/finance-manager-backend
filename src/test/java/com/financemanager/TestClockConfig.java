package com.financemanager;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.LocalDate;

@TestConfiguration
public class TestClockConfig {

	public static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

	@Bean
	@Primary
	MutableClock testClock() {
		return new MutableClock(TODAY);
	}
}
