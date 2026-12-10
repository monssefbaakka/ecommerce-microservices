package com.monssef.notificationservice.notification;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Plain unit test: the email of each event
class EmailComposerTest {

    private final EmailComposer composer = new EmailComposer();

    @Test
    void shouldComposeAnEmailForEveryOrderType() {
        JsonNode event = json("{\"orderId\": 7, \"userEmail\": \"john@example.com\", \"total\": 10, \"amount\": 10}");

        assertThat(EmailComposer.TYPES).containsAll(EmailComposer.ORDER_TYPES);
        assertThat(EmailComposer.ORDER_TYPES).allSatisfy(type -> {
            Email email = composer.compose(type, event);
            assertThat(email.to()).isEqualTo("john@example.com");
            assertThat(email.subject()).contains("n°7");
        });
    }

    @Test
    void shouldWriteThePriceInFrench() {
        Email email = composer.compose("order.paid",
                json("{\"orderId\": 7, \"userEmail\": \"john@example.com\", \"total\": 1999.9}"));

        assertThat(email.text()).contains("1999,90 €");
    }

    @Test
    void shouldTellAnExpiredOrderFromACancelledOne() {
        String event = "{\"orderId\": 7, \"userEmail\": \"john@example.com\", \"reason\": \"%s\"}";

        assertThat(composer.compose("order.cancelled", json(event.formatted("EXPIRED"))).text()).contains("pas été payée à temps");
        assertThat(composer.compose("order.cancelled", json(event.formatted("CUSTOMER"))).text()).contains("vous l'avez demandé");
    }

    @Test
    void shouldTellTheEmployeeTheirLeaveIsApproved() {
        Email email = composer.compose("leave.approved", json("""
                {"leaveRequestId": 3, "employeeEmail": "amina@example.com", "employeeFirstName": "Amina",
                 "leaveTypeName": "Congé annuel", "startDate": "2030-02-04", "endDate": "2030-02-08", "daysCount": 5}
                """));

        assertThat(email.to()).isEqualTo("amina@example.com");
        assertThat(email.subject()).isEqualTo("Congé approuvé du 04/02/2030 au 08/02/2030");
        assertThat(email.text()).startsWith("Bonjour Amina,")
                .contains("Votre demande de congé annuel du 04/02/2030 au 08/02/2030 est approuvée : 5 jour(s)");
    }

    @Test
    void shouldTellTheEmployeeTheirPayslipIsReady_withoutAnyAmount() {
        Email email = composer.compose("payroll.generated", json("""
                {"payslipId": 9, "employeeEmail": "amina@example.com", "employeeFirstName": "Amina",
                 "year": 2026, "month": 12}
                """));

        assertThat(email.to()).isEqualTo("amina@example.com");
        assertThat(email.subject()).isEqualTo("Bulletin de paie de décembre 2026");
        assertThat(email.text()).startsWith("Bonjour Amina,")
                .contains("Votre bulletin de paie de décembre 2026 est disponible");
    }

    @Test
    void shouldWelcomeANewEmployee_withTheirDayAndPosition() {
        Email email = composer.compose("employee.created", json("""
                {"eventVersion": 1, "employeeId": 4, "employeeEmail": "amina@example.com", "employeeFirstName": "Amina",
                 "hireDate": "2026-12-01", "positionTitle": "Comptable", "departmentName": "Finance"}
                """));

        assertThat(email.to()).isEqualTo("amina@example.com");
        assertThat(email.subject()).isEqualTo("Bienvenue ! Votre arrivée le 01/12/2026");
        assertThat(email.text()).startsWith("Bonjour Amina,")
                .contains("Votre arrivée au poste de Comptable (Finance) est prévue le 01/12/2026.");
    }

    @Test
    void shouldGiveTheLastDay_toAnEmployeeWhoLeaves() {
        Email email = composer.compose("employee.terminated", json("""
                {"eventVersion": 1, "employeeId": 4, "employeeEmail": "amina@example.com", "employeeFirstName": "Amina",
                 "terminationDate": "2030-06-30"}
                """));

        assertThat(email.to()).isEqualTo("amina@example.com");
        assertThat(email.subject()).isEqualTo("Votre départ le 30/06/2030");
        assertThat(email.text()).contains("votre dernier jour dans l'entreprise est le 30/06/2030");
    }

    @Test
    void shouldRefuseAnEmployeeEventOfAnotherVersion() {
        assertThatThrownBy(() -> composer.compose("employee.terminated", json("""
                {"eventVersion": 2, "employeeEmail": "amina@example.com", "terminationDate": "2030-06-30"}
                """))).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported version 2 of employee.terminated");
        assertThatThrownBy(() -> composer.compose("employee.created", json("""
                {"employeeEmail": "amina@example.com", "hireDate": "2026-12-01"}
                """))).hasMessage("Unsupported version 0 of employee.created");
    }

    @Test
    void shouldRefuseAnUnknownTypeOrAnEventWithoutRecipient() {
        assertThatThrownBy(() -> composer.compose("order.shipped", json("{\"orderId\": 7, \"userEmail\": \"john@example.com\"}")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> composer.compose("order.paid", json("{\"orderId\": 7}")))
                .isInstanceOf(RuntimeException.class);
    }

    private JsonNode json(String json) {
        return JsonMapper.shared().readTree(json);
    }
}
