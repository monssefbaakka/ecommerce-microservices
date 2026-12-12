package com.monssef.hrservice.employee;

import com.monssef.hrservice.messaging.Outbox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EmployeeEventsTest {

    @Mock
    private Outbox outbox;

    @InjectMocks
    private EmployeeEvents events;

    private final Employee manager = employee(1L, "manager@example.com", null);
    private final Employee amina = employee(2L, "amina@example.com", manager);

    @Test
    void created_shouldTellWhoTheEmployeeIs_inVersion1() {
        events.created(amina);

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).append(eq("employee.created"), payload.capture());
        assertThat(payload.getValue()).isEqualTo(new EmployeeEvents.EmployeeCreatedEvent(1, 2L, "E-2",
                "amina@example.com", "First2", "Last2", LocalDate.of(2024, 1, 1), 3L, "Accountant", 10L, "Finance", 1L,
                "FIN", "E-1"));
    }

    @Test
    void created_shouldHaveNoManager_atTheTopOfTheOrganization() {
        events.created(manager);

        ArgumentCaptor<EmployeeEvents.EmployeeCreatedEvent> payload =
                ArgumentCaptor.forClass(EmployeeEvents.EmployeeCreatedEvent.class);
        verify(outbox).append(eq(EmployeeEvents.CREATED), payload.capture());
        assertThat(payload.getValue().managerId()).isNull();
        assertThat(payload.getValue().managerEmployeeNumber()).isNull();
    }

    @Test
    void terminated_shouldGiveTheLastDay_inVersion1() {
        amina.terminate(LocalDate.of(2030, 6, 30));

        events.terminated(amina);

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).append(eq("employee.terminated"), payload.capture());
        assertThat(payload.getValue()).isEqualTo(new EmployeeEvents.EmployeeTerminatedEvent(1, 2L, "E-2",
                "amina@example.com", "First2", "Last2", LocalDate.of(2030, 6, 30)));
    }
}
