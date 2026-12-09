package com.monssef.hrservice.attendance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;

/**
 * How a day of attendance is counted: the time worked between the check-in and the check-out, the lateness of the
 * check-in and the overtime. Plain Java, without Spring: the values come from the configuration (AttendanceConfig),
 * the unit tests give their own. Every result is in whole minutes, the seconds are dropped.
 */
public class AttendanceRules {

    private final LocalTime workStart;
    private final Duration lateTolerance;
    private final Duration dailyHours;
    private final Duration unpaidBreak;
    private final Duration breakAfter;

    /**
     * @param workStart     when the working day starts
     * @param lateTolerance a check-in up to this long after the start is on time
     * @param dailyHours    the time worked a working day is expected to have: beyond it is overtime
     * @param unpaidBreak   the break taken off a day longer than {@code breakAfter} (lunch)
     * @param breakAfter    a day up to this long has no break
     */
    public AttendanceRules(LocalTime workStart, Duration lateTolerance, Duration dailyHours, Duration unpaidBreak,
                           Duration breakAfter) {
        requireNotNegative("late tolerance", lateTolerance);
        requireNotNegative("unpaid break", unpaidBreak);
        requireNotNegative("break after", breakAfter);
        if (dailyHours.isNegative() || dailyHours.isZero()) {
            throw new IllegalArgumentException("daily hours must be positive: " + dailyHours);
        }
        this.workStart = workStart;
        this.lateTolerance = lateTolerance;
        this.dailyHours = dailyHours;
        this.unpaidBreak = unpaidBreak;
        this.breakAfter = breakAfter;
    }

    /**
     * Minutes late of a check-in on a working day, counted from the start of the day: 0 within the tolerance, the
     * whole delay beyond it (09:25 with 10 minutes of tolerance is 25 minutes late). The seconds of the check-in
     * do not count. Nobody is late on a day off.
     */
    public int lateMinutes(LocalTime checkIn, boolean workingDay) {
        LocalTime minute = checkIn.truncatedTo(ChronoUnit.MINUTES);
        if (!workingDay || !minute.isAfter(workStart.plus(lateTolerance))) {
            return 0;
        }
        return (int) Duration.between(workStart, minute).toMinutes();
    }

    /**
     * The time between the check-in and the check-out, without the unpaid break once the day is long enough. The
     * break only takes what is beyond {@code breakAfter}: one minute more never takes a whole break off.
     */
    public int workedMinutes(Instant checkIn, Instant checkOut) {
        if (checkOut.isBefore(checkIn)) {
            throw new IllegalArgumentException("check-out %s is before check-in %s".formatted(checkOut, checkIn));
        }
        Duration span = Duration.between(checkIn, checkOut);
        Duration beyond = span.minus(breakAfter);
        if (beyond.isPositive()) {
            span = span.minus(beyond.compareTo(unpaidBreak) < 0 ? beyond : unpaidBreak);
        }
        return (int) span.toMinutes();
    }

    // Beyond the daily hours on a working day; every minute worked on a day off
    public int overtimeMinutes(int workedMinutes, boolean workingDay) {
        return workingDay ? Math.max(0, workedMinutes - (int) dailyHours.toMinutes()) : workedMinutes;
    }

    public AttendanceStatus statusOf(int lateMinutes) {
        return lateMinutes > 0 ? AttendanceStatus.LATE : AttendanceStatus.PRESENT;
    }

    private static void requireNotNegative(String name, Duration value) {
        if (value.isNegative()) {
            throw new IllegalArgumentException(name + " cannot be negative: " + value);
        }
    }
}
