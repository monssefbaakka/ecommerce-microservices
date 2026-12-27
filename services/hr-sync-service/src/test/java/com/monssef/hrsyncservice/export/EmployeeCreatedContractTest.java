package com.monssef.hrsyncservice.export;

import com.monssef.hrsyncservice.messaging.MessagingConfig;
import com.monssef.hrsyncservice.support.Contracts;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * This side of the contract of the event hr-sync-service reads (contracts/events): the payload of the contract
 * fills every field of the record. A field added to the record must be added to the contract first, which then fails
 * the build of the producer until it sends it.
 */
class EmployeeCreatedContractTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void event_shouldBeReadFromTheContract() {
        List<Contracts.Event> contracts = Contracts.readBy("hr-sync-service");

        assertThat(contracts).extracting(Contracts.Event::type).containsExactly(MessagingConfig.EMPLOYEE_CREATED);
        EmployeeCreated event = json.treeToValue(contracts.getFirst().payload(), EmployeeCreated.class);
        assertThat(event).isEqualTo(new EmployeeCreated(1, "E-2", "amina@example.com", "Amina",
                "Benali", LocalDate.of(2026, 12, 1), "Comptable", "FIN", "E-1"));
    }
}
