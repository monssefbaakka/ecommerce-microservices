package com.monssef.hrsyncservice.synclog;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// A synchronisation with SAP (V1): made RUNNING, then finished once, never changed afterwards
@Entity
@Table(name = "sync_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SyncLog {

    private static final int MAX_MESSAGE = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SyncDirection direction;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 20)
    private SyncTrigger trigger;

    // The email of the HR_ADMIN who started it, the employee number of an event; null for the nightly import
    private String triggeredBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SyncStatus status;

    @Column(nullable = false)
    private Instant startedAt;

    private Instant finishedAt;

    private int readCount;
    private int createdCount;
    private int updatedCount;
    private int unchangedCount;
    private int terminatedCount;
    private int skippedCount;
    private int failedCount;

    @Column(length = MAX_MESSAGE)
    private String message;

    @ElementCollection
    @CollectionTable(name = "sync_log_errors", joinColumns = @JoinColumn(name = "sync_log_id"))
    @OrderColumn(name = "position")
    private List<SyncError> errors = new ArrayList<>();

    public SyncLog(SyncDirection direction, SyncTrigger trigger, String triggeredBy, Instant startedAt) {
        this.direction = direction;
        this.trigger = trigger;
        this.triggeredBy = triggeredBy;
        this.status = SyncStatus.RUNNING;
        this.startedAt = startedAt;
    }

    // SUCCESS when nothing failed, PARTIAL otherwise
    void finish(SyncReport report, Instant at) {
        apply(report, at, report.failed() == 0 ? SyncStatus.SUCCESS : SyncStatus.PARTIAL, null);
    }

    // Stopped before the end: what was done until then is kept
    void fail(SyncReport report, Instant at, String reason) {
        apply(report, at, SyncStatus.FAILED, reason);
    }

    private void apply(SyncReport report, Instant at, SyncStatus status, String message) {
        if (this.status != SyncStatus.RUNNING) {
            throw new IllegalStateException("Sync " + id + " is already " + this.status);
        }
        this.status = status;
        this.finishedAt = at;
        this.readCount = report.read();
        this.createdCount = report.created();
        this.updatedCount = report.updated();
        this.unchangedCount = report.unchanged();
        this.terminatedCount = report.terminated();
        this.skippedCount = report.skipped();
        this.failedCount = report.failed();
        this.message = truncate(message);
        report.errors().forEach(error -> errors.add(new SyncError(error.employeeNumber(), truncate(error.message()))));
    }

    private static String truncate(String text) {
        return text == null || text.length() <= MAX_MESSAGE ? text : text.substring(0, MAX_MESSAGE - 3) + "...";
    }
}
