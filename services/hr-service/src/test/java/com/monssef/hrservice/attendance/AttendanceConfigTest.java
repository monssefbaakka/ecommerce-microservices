package com.monssef.hrservice.attendance;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Instant;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

// hr.attendance read into the AttendanceRules, the way application.yml writes it
class AttendanceConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AttendanceConfig.class);

    @Test
    void shouldReadEveryValue() {
        runner.withPropertyValues(
                        "hr.attendance.work-start=08:30",
                        "hr.attendance.late-tolerance=5m",
                        "hr.attendance.daily-hours=7h",
                        "hr.attendance.unpaid-break=30m",
                        "hr.attendance.break-after=4h")
                .run(context -> {
                    AttendanceRules rules = context.getBean(AttendanceRules.class);
                    assertThat(rules.lateMinutes(LocalTime.of(8, 35), true)).isZero();
                    assertThat(rules.lateMinutes(LocalTime.of(8, 36), true)).isEqualTo(6);
                    // 08:30 to 16:30: 8 hours less 30 minutes of break, 30 minutes over the 7 hours
                    int worked = rules.workedMinutes(Instant.parse("2026-12-08T08:30:00Z"),
                            Instant.parse("2026-12-08T16:30:00Z"));
                    assertThat(worked).isEqualTo(450);
                    assertThat(rules.overtimeMinutes(worked, true)).isEqualTo(30);
                });
    }

    @Test
    void shouldStartAt9WithoutToleranceNorBreak_whenNothingIsConfigured() {
        runner.run(context -> {
            AttendanceRules rules = context.getBean(AttendanceRules.class);
            assertThat(rules.lateMinutes(LocalTime.of(9, 1), true)).isEqualTo(1);
            assertThat(rules.workedMinutes(Instant.parse("2026-12-08T09:00:00Z"),
                    Instant.parse("2026-12-08T18:00:00Z"))).isEqualTo(540);
        });
    }

    @Test
    void shouldStopTheStartup_onAStartThatDoesNotParse() {
        runner.withPropertyValues("hr.attendance.work-start=9h")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasStackTraceContaining("Invalid hr.attendance.work-start (HH:mm): 9h"));
    }

    @Test
    void shouldStopTheStartup_onANegativeTolerance() {
        runner.withPropertyValues("hr.attendance.late-tolerance=-5m")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasStackTraceContaining("late tolerance cannot be negative"));
    }
}
