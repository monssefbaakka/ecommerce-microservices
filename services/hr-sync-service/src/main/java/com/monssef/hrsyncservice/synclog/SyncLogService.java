package com.monssef.hrsyncservice.synclog;

import com.monssef.hrsyncservice.common.ResourceNotFoundException;
import com.monssef.hrsyncservice.synclog.dto.SyncLogDTO;
import com.monssef.hrsyncservice.synclog.dto.SyncLogSummaryDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;

/**
 * Writes and reads the sync log. Each write is a transaction of its own (REQUIRES_NEW): a synchronisation that fails,
 * or a message of employee.created rolled back to be tried again, still leaves its line.
 */
@Service
@RequiredArgsConstructor
public class SyncLogService {

    private final SyncLogRepository logs;
    private final Clock clock;

    // An import still RUNNING after this long was stopped with its instance: marked FAILED so the next can start
    @Value("${sync.import.abandon-after}")
    private Duration abandonAfter;

    /**
     * A new line, RUNNING. For an import, fails with a DataIntegrityViolationException while another import is
     * RUNNING (unique index of V1), on any instance.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long start(SyncDirection direction, SyncTrigger trigger, String triggeredBy) {
        if (direction == SyncDirection.SAP_TO_HR) {
            logs.abandon(direction, clock.instant().minus(abandonAfter), clock.instant());
        }
        return logs.saveAndFlush(new SyncLog(direction, trigger, triggeredBy, clock.instant())).getId();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void finish(Long id, SyncReport report) {
        load(id).finish(report, clock.instant());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(Long id, SyncReport report, String reason) {
        load(id).fail(report, clock.instant(), reason);
    }

    @Transactional(readOnly = true)
    public SyncLogDTO find(Long id) {
        return SyncLogDTO.from(load(id));
    }

    @Transactional(readOnly = true)
    public Page<SyncLogSummaryDTO> search(SyncDirection direction, SyncStatus status, Pageable pageable) {
        return logs.search(direction, status, pageable).map(SyncLogSummaryDTO::from);
    }

    private SyncLog load(Long id) {
        return logs.findById(id).orElseThrow(() -> new ResourceNotFoundException("Sync log", id));
    }
}
