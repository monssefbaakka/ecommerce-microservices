package com.monssef.orderservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

// Runs the @Scheduled jobs (PendingOrderExpiry, ReservationSweeper, OutboxPublisher) on the background threads
// of each instance: several (spring.task.scheduling), so that a slow job does not hold the events back
@Configuration
@EnableScheduling
public class SchedulingConfig {

    // The time the jobs read: a fixed one in their unit tests
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
