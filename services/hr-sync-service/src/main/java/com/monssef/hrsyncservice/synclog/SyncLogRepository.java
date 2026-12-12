package com.monssef.hrsyncservice.synclog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface SyncLogRepository extends JpaRepository<SyncLog, Long> {

    // Each filter applies only when given
    @Query("""
            SELECT s FROM SyncLog s
            WHERE (:direction IS NULL OR s.direction = :direction) AND (:status IS NULL OR s.status = :status)
            """)
    Page<SyncLog> search(@Param("direction") SyncDirection direction, @Param("status") SyncStatus status,
                         Pageable pageable);

    // The imports of an instance stopped in the middle (killed, restarted): they would block every next import
    @Modifying
    @Query("""
            UPDATE SyncLog s SET s.status = com.monssef.hrsyncservice.synclog.SyncStatus.FAILED, s.finishedAt = :now,
                   s.message = 'Abandoned: the instance running it stopped before the end'
            WHERE s.status = com.monssef.hrsyncservice.synclog.SyncStatus.RUNNING
              AND s.direction = :direction AND s.startedAt < :startedBefore
            """)
    int abandon(@Param("direction") SyncDirection direction, @Param("startedBefore") Instant startedBefore,
                @Param("now") Instant now);
}
