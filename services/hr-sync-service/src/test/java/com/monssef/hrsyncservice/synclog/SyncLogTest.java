package com.monssef.hrsyncservice.synclog;

import com.monssef.hrsyncservice.hr.SyncOutcome;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SyncLogTest {

    private static final Instant START = Instant.parse("2026-12-11T01:00:00Z");
    private static final Instant END = Instant.parse("2026-12-11T01:03:00Z");

    @Test
    void finish_shouldBeSuccess_whenNothingFailed_withTheCountsOfTheReport() {
        SyncLog log = new SyncLog(SyncDirection.SAP_TO_HR, SyncTrigger.SCHEDULED, null, START);
        SyncReport report = new SyncReport();
        report.read(5);
        report.count(SyncOutcome.CREATED);
        report.count(SyncOutcome.UPDATED);
        report.count(SyncOutcome.UNCHANGED);
        report.count(SyncOutcome.TERMINATED);
        report.count(SyncOutcome.SKIPPED);

        log.finish(report, END);

        assertThat(log.getStatus()).isEqualTo(SyncStatus.SUCCESS);
        assertThat(log.getFinishedAt()).isEqualTo(END);
        assertThat(log.getReadCount()).isEqualTo(5);
        assertThat(log.getCreatedCount()).isEqualTo(1);
        assertThat(log.getUpdatedCount()).isEqualTo(1);
        assertThat(log.getUnchangedCount()).isEqualTo(1);
        assertThat(log.getTerminatedCount()).isEqualTo(1);
        assertThat(log.getSkippedCount()).isEqualTo(1);
        assertThat(log.getFailedCount()).isZero();
        assertThat(log.getMessage()).isNull();
    }

    @Test
    void finish_shouldBePartial_whenAnEmployeeFailed_keepingEachError() {
        SyncLog log = new SyncLog(SyncDirection.SAP_TO_HR, SyncTrigger.MANUAL, "admin@example.com", START);
        SyncReport report = new SyncReport();
        report.read(2);
        report.count(SyncOutcome.CREATED);
        report.fail("E002", "Manager E009 is not known yet");

        log.finish(report, END);

        assertThat(log.getStatus()).isEqualTo(SyncStatus.PARTIAL);
        assertThat(log.getFailedCount()).isEqualTo(1);
        assertThat(log.getErrors()).singleElement().satisfies(error -> {
            assertThat(error.getEmployeeNumber()).isEqualTo("E002");
            assertThat(error.getMessage()).isEqualTo("Manager E009 is not known yet");
        });
    }

    @Test
    void fail_shouldKeepTheReason_andWhatWasDoneUntilThen() {
        SyncLog log = new SyncLog(SyncDirection.SAP_TO_HR, SyncTrigger.MANUAL, "admin@example.com", START);
        SyncReport report = new SyncReport();
        report.read(10);
        report.count(SyncOutcome.CREATED);

        log.fail(report, END, "HR service unavailable");

        assertThat(log.getStatus()).isEqualTo(SyncStatus.FAILED);
        assertThat(log.getMessage()).isEqualTo("HR service unavailable");
        assertThat(log.getCreatedCount()).isEqualTo(1);
    }

    @Test
    void aLongMessage_shouldBeCut_toFitItsColumn() {
        SyncLog log = new SyncLog(SyncDirection.SAP_TO_HR, SyncTrigger.MANUAL, "admin@example.com", START);
        SyncReport report = new SyncReport();
        report.fail("E002", "x".repeat(5000));

        log.fail(report, END, "y".repeat(5000));

        assertThat(log.getMessage()).hasSize(1000).endsWith("...");
        assertThat(log.getErrors().getFirst().getMessage()).hasSize(1000);
    }

    @Test
    void aSyncShouldEndOnce() {
        SyncLog log = new SyncLog(SyncDirection.SAP_TO_HR, SyncTrigger.MANUAL, "admin@example.com", START);
        log.finish(new SyncReport(), END);

        assertThatThrownBy(() -> log.fail(new SyncReport(), END, "late")).isInstanceOf(IllegalStateException.class);
    }
}
