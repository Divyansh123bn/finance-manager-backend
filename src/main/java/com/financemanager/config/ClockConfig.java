package com.financemanager.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * "Today" for bill status, payment dates, goal date checks and recurring generation is the calendar date in the
 * application time zone (app.timezone), never the server's default zone.
 */
@Configuration
public class ClockConfig {

	@Bean
	Clock clock(@Value("${app.timezone}") String timezone) {
		return Clock.system(ZoneId.of(timezone));
	}
}
