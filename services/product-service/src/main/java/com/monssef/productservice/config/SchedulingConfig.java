package com.monssef.productservice.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Runs the @Scheduled job (ProcessedEvents) on a background thread of each instance
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
