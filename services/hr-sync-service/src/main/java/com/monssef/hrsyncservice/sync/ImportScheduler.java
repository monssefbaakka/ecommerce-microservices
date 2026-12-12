package com.monssef.hrsyncservice.sync;

import com.monssef.hrsyncservice.synclog.SyncTrigger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

// The nightly import, at sync.import.cron (Casablanca time). "-" turns it off: imports are then only started by hand
@Slf4j
@Component
@RequiredArgsConstructor
public class ImportScheduler {

    private final EmployeeImport employeeImport;

    @Scheduled(cron = "${sync.import.cron}", zone = "Africa/Casablanca")
    public void nightly() {
        try {
            employeeImport.runNow(SyncTrigger.SCHEDULED, null);
        } catch (ResponseStatusException e) {
            if (e.getStatusCode() != HttpStatus.CONFLICT) {
                throw e;
            }
            // Started by hand a little earlier, or by another instance at the same time: one is enough
            log.info("Nightly import skipped: an import is already running");
        }
    }
}
