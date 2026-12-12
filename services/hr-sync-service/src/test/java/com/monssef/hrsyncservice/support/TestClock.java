package com.monssef.hrsyncservice.support;

import com.monssef.hrsyncservice.config.ClockConfig;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * The clock of the integration tests, in place of ClockConfig's: the time of Casablanca, until a test stops
 * it at a moment of its own (a token about to expire).
 */
public class TestClock extends Clock {

    private volatile Instant stoppedAt;

    // Stops the clock at this local time of Casablanca
    public void setTo(String localDateTime) {
        stoppedAt = LocalDateTime.parse(localDateTime).atZone(ClockConfig.ZONE).toInstant();
    }

    // Moves a stopped clock forward
    public void advance(java.time.Duration duration) {
        stoppedAt = instant().plus(duration);
    }

    public void reset() {
        stoppedAt = null;
    }

    @Override
    public Instant instant() {
        Instant stopped = stoppedAt;
        return stopped != null ? stopped : Instant.now();
    }

    @Override
    public ZoneId getZone() {
        return ClockConfig.ZONE;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("The company's clock stays in " + ClockConfig.ZONE);
    }
}
