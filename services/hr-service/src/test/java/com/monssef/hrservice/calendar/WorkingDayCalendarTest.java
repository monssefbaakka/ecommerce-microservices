package com.monssef.hrservice.calendar;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkingDayCalendarTest {

    // 1 January and 18 November every year, 20 March in 2026 only
    private final WorkingDayCalendar calendar = new WorkingDayCalendar(
            Set.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            Set.of(MonthDay.of(1, 1), MonthDay.of(11, 18)),
            Set.of(LocalDate.of(2026, 3, 20)));

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
            "2026-12-07, true",   // Monday
            "2026-12-11, true",   // Friday
            "2026-12-12, false",  // Saturday
            "2026-12-13, false",  // Sunday
            "2026-11-18, false",  // yearly holiday, on a Wednesday
            "2027-11-18, false",  // the same one, the next year
            "2026-03-20, false",  // dated holiday, a Friday
            "2027-03-19, true"    // not a holiday the next year
    })
    void isWorkingDay(LocalDate date, boolean working) {
        assertThat(calendar.isWorkingDay(date)).isEqualTo(working);
    }

    @Test
    void workingDays_shouldSkipTheWeekend() {
        assertThat(calendar.workingDays(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 11))).isEqualTo(5);
        assertThat(calendar.workingDays(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 14))).isEqualTo(2);
        assertThat(calendar.workingDays(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 7))).isEqualTo(1);
    }

    @Test
    void workingDaysByYear_shouldBeEmpty_whenTheDaysAreAllOff() {
        assertThat(calendar.workingDaysByYear(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 13))).isEmpty();
        assertThat(calendar.workingDays(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 3))).isZero();
    }

    // Monday 28 to Thursday 31 December, then Monday 4 and Tuesday 5 January: the 1st is a holiday
    @Test
    void workingDaysByYear_shouldSplitALeaveAcrossTheNewYear() {
        assertThat(calendar.workingDaysByYear(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 5)))
                .isEqualTo(Map.of(2026, 4, 2027, 2));
    }

    @Test
    void workingDaysByYear_shouldRefuseAnEndBeforeTheStart() {
        assertThatThrownBy(() -> calendar.workingDays(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 7)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
