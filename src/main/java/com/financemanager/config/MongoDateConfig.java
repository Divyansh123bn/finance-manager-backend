package com.financemanager.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

/**
 * MongoDB has no date-only type, so a LocalDate is stored as the start of that day. Spring Data would use the JVM's
 * default zone for this; here the application time zone is used instead, so stored dates do not change meaning
 * when the server's zone differs.
 */
@Configuration
public class MongoDateConfig {

	@Bean
	MongoCustomConversions mongoCustomConversions(@Value("${app.timezone}") String timezone) {
		ZoneId zone = ZoneId.of(timezone);
		return new MongoCustomConversions(List.of(new LocalDateToDate(zone), new DateToLocalDate(zone)));
	}

	@WritingConverter
	static class LocalDateToDate implements Converter<LocalDate, Date> {

		private final ZoneId zone;

		LocalDateToDate(ZoneId zone) {
			this.zone = zone;
		}

		@Override
		public Date convert(LocalDate source) {
			return Date.from(source.atStartOfDay(zone).toInstant());
		}
	}

	@ReadingConverter
	static class DateToLocalDate implements Converter<Date, LocalDate> {

		private final ZoneId zone;

		DateToLocalDate(ZoneId zone) {
			this.zone = zone;
		}

		@Override
		public LocalDate convert(Date source) {
			return source.toInstant().atZone(zone).toLocalDate();
		}
	}
}
