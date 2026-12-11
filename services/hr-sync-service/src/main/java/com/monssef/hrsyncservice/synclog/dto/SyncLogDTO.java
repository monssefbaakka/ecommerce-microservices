package com.monssef.hrsyncservice.synclog.dto;

import com.monssef.hrsyncservice.synclog.SyncDirection;
import com.monssef.hrsyncservice.synclog.SyncLog;
import com.monssef.hrsyncservice.synclog.SyncStatus;
import com.monssef.hrsyncservice.synclog.SyncTrigger;

import java.time.Instant;
import java.util.List;

// A synchronisation with each employee that failed and why
public record SyncLogDTO(Long id, SyncDirection direction, SyncTrigger trigger, String triggeredBy, SyncStatus status,
                         Instant startedAt, Instant finishedAt, int read, int created, int updated, int unchanged,
                         int terminated, int skipped, int failed, String message, List<SyncErrorDTO> errors) {

    public static SyncLogDTO from(SyncLog log) {
        return new SyncLogDTO(log.getId(), log.getDirection(), log.getTrigger(), log.getTriggeredBy(), log.getStatus(),
                log.getStartedAt(), log.getFinishedAt(), log.getReadCount(), log.getCreatedCount(),
                log.getUpdatedCount(), log.getUnchangedCount(), log.getTerminatedCount(), log.getSkippedCount(),
                log.getFailedCount(), log.getMessage(),
                log.getErrors().stream().map(e -> new SyncErrorDTO(e.getEmployeeNumber(), e.getMessage())).toList());
    }

    public record SyncErrorDTO(String employeeNumber, String message) {
    }
}
