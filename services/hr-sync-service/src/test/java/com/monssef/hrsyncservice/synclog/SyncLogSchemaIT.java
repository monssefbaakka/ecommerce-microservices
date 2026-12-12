package com.monssef.hrsyncservice.synclog;

import com.monssef.hrsyncservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The rules of V1 the database keeps, whatever the code does
class SyncLogSchemaIT extends IntegrationTest {

    @Test
    void aLine_shouldBeFinished_exactlyWhenItIsNoLongerRunning() {
        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO sync_log (direction, trigger_type, status, started_at, "
                + "finished_at) VALUES ('SAP_TO_HR', 'MANUAL', 'RUNNING', now(), now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO sync_log (direction, trigger_type, status, started_at) "
                + "VALUES ('SAP_TO_HR', 'MANUAL', 'SUCCESS', now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void manyNewHires_mayRunAtTheSameTime_butOneImportOnly() {
        assertThatCode(() -> {
            jdbcTemplate.update("INSERT INTO sync_log (direction, trigger_type, status, started_at) "
                    + "VALUES ('HR_TO_SAP', 'EVENT', 'RUNNING', now())");
            jdbcTemplate.update("INSERT INTO sync_log (direction, trigger_type, status, started_at) "
                    + "VALUES ('HR_TO_SAP', 'EVENT', 'RUNNING', now())");
            jdbcTemplate.update("INSERT INTO sync_log (direction, trigger_type, status, started_at) "
                    + "VALUES ('SAP_TO_HR', 'MANUAL', 'RUNNING', now())");
        }).doesNotThrowAnyException();

        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO sync_log (direction, trigger_type, status, started_at) "
                + "VALUES ('SAP_TO_HR', 'SCHEDULED', 'RUNNING', now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
