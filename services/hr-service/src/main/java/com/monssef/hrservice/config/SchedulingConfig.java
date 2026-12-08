package com.monssef.hrservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.ZoneId;

// Runs the @Scheduled jobs (OutboxPublisher) on the background threads of each instance
@Configuration
@EnableScheduling
public class SchedulingConfig {

    // The company works on Moroccan time: "today" for a leave request is the day in Casablanca, whatever the
    // zone of the server. A fixed clock in the unit tests
    public static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");

    @Bean
    public Clock clock() {
        return Clock.system(ZONE);
    }
}
