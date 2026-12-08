package com.monssef.hrservice.calendar;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The working-day calendar of the company, from hr.calendar in application.yml. A date that does not parse
 * stops the startup: a holiday silently ignored would count as a working day in every leave.
 */
@Configuration
@EnableConfigurationProperties(CalendarConfig.CalendarProperties.class)
public class CalendarConfig {

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM-dd");

    @Bean
    public WorkingDayCalendar workingDayCalendar(CalendarProperties properties) {
        return new WorkingDayCalendar(
                properties.weekend(),
                parse(properties.yearlyHolidays(), text -> MonthDay.parse(text, MONTH_DAY)),
                parse(properties.holidays(), LocalDate::parse));
    }

    private static <T> Set<T> parse(List<String> values, Function<String, T> parser) {
        return values.stream().map(value -> {
            try {
                return parser.apply(value.trim());
            } catch (DateTimeParseException e) {
                throw new IllegalStateException("Invalid holiday in hr.calendar: " + value, e);
            }
        }).collect(Collectors.toSet());
    }

    /**
     * @param weekend        e.g. SATURDAY, SUNDAY
     * @param yearlyHolidays MM-dd, the same day every year
     * @param holidays       yyyy-MM-dd, the holidays that move from one year to the next
     */
    @ConfigurationProperties("hr.calendar")
    public record CalendarProperties(Set<DayOfWeek> weekend, List<String> yearlyHolidays, List<String> holidays) {

        public CalendarProperties {
            weekend = weekend == null ? Set.of() : weekend;
            yearlyHolidays = yearlyHolidays == null ? List.of() : yearlyHolidays;
            holidays = holidays == null ? List.of() : holidays;
        }
    }
}
