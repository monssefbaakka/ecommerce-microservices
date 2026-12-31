package com.monssef.hrsyncservice.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Runs the nightly import (ImportScheduler) and the clean-up of ProcessedEvents on a background thread of each
// instance; only one of them gets to import
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
