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
