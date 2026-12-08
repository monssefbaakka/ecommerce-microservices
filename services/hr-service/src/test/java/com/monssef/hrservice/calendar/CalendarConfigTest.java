package com.monssef.hrservice.calendar;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

// hr.calendar read into the WorkingDayCalendar, the way application.yml writes it
class CalendarConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(CalendarConfig.class);

    @Test
    void shouldReadTheWeekendAndBothKindsOfHolidays() {
        runner.withPropertyValues(
                        "hr.calendar.weekend=SATURDAY,SUNDAY",
                        "hr.calendar.yearly-holidays[0]=11-18",
                        "hr.calendar.holidays[0]=2026-03-20")
                .run(context -> {
                    WorkingDayCalendar calendar = context.getBean(WorkingDayCalendar.class);
                    assertThat(calendar.isWorkingDay(LocalDate.of(2026, 12, 12))).isFalse(); // Saturday
                    assertThat(calendar.isWorkingDay(LocalDate.of(2030, 11, 18))).isFalse();
                    assertThat(calendar.isWorkingDay(LocalDate.of(2026, 3, 20))).isFalse();
                    assertThat(calendar.isWorkingDay(LocalDate.of(2026, 12, 8))).isTrue();
                });
    }

    @Test
    void shouldCountEveryDay_whenNothingIsConfigured() {
        runner.run(context -> assertThat(context.getBean(WorkingDayCalendar.class)
                .isWorkingDay(LocalDate.of(2026, 12, 12))).isTrue());
    }

    @Test
    void shouldStopTheStartup_onAHolidayThatDoesNotParse() {
        runner.withPropertyValues("hr.calendar.holidays[0]=2026-02-30")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasStackTraceContaining("Invalid holiday in hr.calendar: 2026-02-30"));
    }
}
