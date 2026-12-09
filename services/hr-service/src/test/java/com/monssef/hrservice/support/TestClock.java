package com.monssef.hrservice.support;

import com.monssef.hrservice.config.SchedulingConfig;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * The clock of the integration tests, in place of SchedulingConfig's: the time of Casablanca, until a test stops
 * it at a moment of its own (a check-in at 09:25). IntegrationTest sets it back to the real time before each test.
 */
public class TestClock extends Clock {

    private volatile Instant stoppedAt;

    // Stops the clock at this local time of Casablanca
    public void setTo(String localDateTime) {
        stoppedAt = LocalDateTime.parse(localDateTime).atZone(SchedulingConfig.ZONE).toInstant();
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
        return SchedulingConfig.ZONE;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("The company's clock stays in " + SchedulingConfig.ZONE);
    }
}
