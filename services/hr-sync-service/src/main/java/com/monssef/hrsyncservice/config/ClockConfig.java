package com.monssef.hrsyncservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class ClockConfig {

    // The company works on Moroccan time, like hr-service. A fixed clock in the unit tests
    public static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");

    @Bean
    public Clock clock() {
        return Clock.system(ZONE);
    }
}
