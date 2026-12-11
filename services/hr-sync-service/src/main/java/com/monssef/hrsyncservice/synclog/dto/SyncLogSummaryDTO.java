package com.monssef.hrsyncservice.synclog.dto;

import com.monssef.hrsyncservice.synclog.SyncDirection;
import com.monssef.hrsyncservice.synclog.SyncLog;
import com.monssef.hrsyncservice.synclog.SyncStatus;
import com.monssef.hrsyncservice.synclog.SyncTrigger;

import java.time.Instant;

// A line of GET /api/sync/logs: the counts, without the errors (GET /api/sync/logs/{id})
public record SyncLogSummaryDTO(Long id, SyncDirection direction, SyncTrigger trigger, String triggeredBy,
                                SyncStatus status, Instant startedAt, Instant finishedAt, int read, int created,
                                int updated, int unchanged, int terminated, int skipped, int failed, String message) {

    public static SyncLogSummaryDTO from(SyncLog log) {
        return new SyncLogSummaryDTO(log.getId(), log.getDirection(), log.getTrigger(), log.getTriggeredBy(),
                log.getStatus(), log.getStartedAt(), log.getFinishedAt(), log.getReadCount(), log.getCreatedCount(),
                log.getUpdatedCount(), log.getUnchangedCount(), log.getTerminatedCount(), log.getSkippedCount(),
                log.getFailedCount(), log.getMessage());
    }
}
