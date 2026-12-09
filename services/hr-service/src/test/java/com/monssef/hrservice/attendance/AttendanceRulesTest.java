package com.monssef.hrservice.attendance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttendanceRulesTest {

    // The values of application.yml: 09:00, 10 minutes of tolerance, 8 hours a day, 1 hour off past 6 hours
    private final AttendanceRules rules = new AttendanceRules(LocalTime.of(9, 0), Duration.ofMinutes(10),
            Duration.ofHours(8), Duration.ofHours(1), Duration.ofHours(6));

    @ParameterizedTest(name = "check-in at {0}: {1} minutes late")
    @CsvSource({
            "07:45, 0",     // early
            "09:00, 0",     // on the dot
            "09:10, 0",     // last minute of the tolerance
            "09:10:59, 0",  // still within it, the seconds do not count
            "09:11, 11",    // beyond it: the whole delay from 09:00
            "09:25, 25",
            "14:00, 300"
    })
    void lateMinutes_onAWorkingDay(LocalTime checkIn, int late) {
        assertThat(rules.lateMinutes(checkIn, true)).isEqualTo(late);
    }

    @Test
    void lateMinutes_shouldBeZero_onADayOff() {
        assertThat(rules.lateMinutes(LocalTime.of(14, 0), false)).isZero();
    }

    @Test
    void lateMinutes_withoutTolerance_shouldCountTheFirstMinute() {
        AttendanceRules strict = new AttendanceRules(LocalTime.of(8, 30), Duration.ZERO, Duration.ofHours(8),
                Duration.ZERO, Duration.ZERO);

        assertThat(strict.lateMinutes(LocalTime.of(8, 30), true)).isZero();
        assertThat(strict.lateMinutes(LocalTime.of(8, 31), true)).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0} to {1}: {2} minutes worked")
    @CsvSource({
            "09:00, 09:00, 0",
            "09:00, 12:30, 210",    // short day, no break
            "09:00, 15:00, 360",    // exactly 6 hours: still no break
            "09:00, 15:20, 360",    // 20 minutes past 6 hours: those 20 minutes are the break
            "09:00, 16:00, 360",    // 7 hours, a whole break off
            "09:00, 18:00, 480",    // the usual day
            "08:00, 20:30, 690",
            "09:00:40, 18:00:10, 479" // the seconds are dropped from the total, not from each end
    })
    void workedMinutes(LocalTime checkIn, LocalTime checkOut, int worked) {
        assertThat(rules.workedMinutes(at(checkIn), at(checkOut))).isEqualTo(worked);
    }

    @Test
    void workedMinutes_withoutBreak_shouldBeTheWholeSpan() {
        AttendanceRules noBreak = new AttendanceRules(LocalTime.of(9, 0), Duration.ZERO, Duration.ofHours(8),
                Duration.ZERO, Duration.ofHours(6));

        assertThat(noBreak.workedMinutes(at(LocalTime.of(9, 0)), at(LocalTime.of(18, 0)))).isEqualTo(540);
    }

    @Test
    void workedMinutes_shouldRefuseACheckOutBeforeTheCheckIn() {
        assertThatThrownBy(() -> rules.workedMinutes(at(LocalTime.of(10, 0)), at(LocalTime.of(9, 0))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "{0} minutes worked, working day {1}: {2} minutes of overtime")
    @CsvSource({
            "0, true, 0",
            "300, true, 0",
            "480, true, 0",
            "481, true, 1",
            "570, true, 90",
            "0, false, 0",
            "240, false, 240"   // a day off is all overtime
    })
    void overtimeMinutes(int worked, boolean workingDay, int overtime) {
        assertThat(rules.overtimeMinutes(worked, workingDay)).isEqualTo(overtime);
    }

    @Test
    void statusOf_shouldBeLate_onlyWithMinutesLate() {
        assertThat(rules.statusOf(0)).isEqualTo(AttendanceStatus.PRESENT);
        assertThat(rules.statusOf(11)).isEqualTo(AttendanceStatus.LATE);
    }

    @Test
    void shouldRefuseNegativeDurationsAndNoDailyHours() {
        LocalTime start = LocalTime.of(9, 0);
        Duration hour = Duration.ofHours(1);

        assertThatThrownBy(() -> new AttendanceRules(start, hour.negated(), hour, hour, hour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AttendanceRules(start, hour, Duration.ZERO, hour, hour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AttendanceRules(start, hour, hour, hour.negated(), hour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AttendanceRules(start, hour, hour, hour, hour.negated()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Instant at(LocalTime time) {
        return Instant.parse("2026-12-08T00:00:00Z").plusNanos(time.toNanoOfDay());
    }
}
