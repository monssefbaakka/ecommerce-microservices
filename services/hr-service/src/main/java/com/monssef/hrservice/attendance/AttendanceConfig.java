package com.monssef.hrservice.attendance;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * The attendance rules of the company, from hr.attendance in application.yml. A value that does not parse, or a
 * negative one, stops the startup.
 */
@Configuration
@EnableConfigurationProperties(AttendanceConfig.AttendanceProperties.class)
public class AttendanceConfig {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    @Bean
    public AttendanceRules attendanceRules(AttendanceProperties properties) {
        LocalTime workStart;
        try {
            workStart = LocalTime.parse(properties.workStart().trim(), TIME);
        } catch (DateTimeParseException e) {
            throw new IllegalStateException("Invalid hr.attendance.work-start (HH:mm): " + properties.workStart(), e);
        }
        return new AttendanceRules(workStart, properties.lateTolerance(), properties.dailyHours(),
                properties.unpaidBreak(), properties.breakAfter());
    }

    /**
     * @param workStart     HH:mm
     * @param lateTolerance e.g. 10m
     * @param dailyHours    e.g. 8h
     * @param unpaidBreak   e.g. 1h
     * @param breakAfter    e.g. 6h
     */
    @ConfigurationProperties("hr.attendance")
    public record AttendanceProperties(String workStart, Duration lateTolerance, Duration dailyHours,
                                       Duration unpaidBreak, Duration breakAfter) {

        public AttendanceProperties {
            workStart = workStart == null ? "09:00" : workStart;
            lateTolerance = lateTolerance == null ? Duration.ZERO : lateTolerance;
            dailyHours = dailyHours == null ? Duration.ofHours(8) : dailyHours;
            unpaidBreak = unpaidBreak == null ? Duration.ZERO : unpaidBreak;
            breakAfter = breakAfter == null ? Duration.ZERO : breakAfter;
        }
    }
}
