package com.monssef.notificationservice.notification;

import com.monssef.notificationservice.support.Contracts;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * This side of the contracts of the events notification-service reads (contracts/events): the payload of each one
 * is enough to write its email. The composer reads some fields with a default (no first name, no position): the
 * expected texts below are those with every field there.
 */
class EventsContractTest {

    private final EmailComposer composer = new EmailComposer();

    @Test
    void everyEventRead_shouldHaveAContract() {
        assertThat(Contracts.readBy("notification-service")).extracting(Contracts.Event::type)
                .containsExactlyInAnyOrderElementsOf(EmailComposer.TYPES);
    }

    @Test
    void everyContract_shouldGiveItsEmail() {
        assertThat(Contracts.readBy("notification-service")).allSatisfy(contract -> {
            Email email = composer.compose(contract.type(), contract.payload());
            String to = EmailComposer.ORDER_TYPES.contains(contract.type()) ? "john@example.com" : "amina@example.com";
            assertThat(email.to()).isEqualTo(to);
            assertThat(email.subject() + "\n" + email.text()).contains(switch (contract.type()) {
                case "order.placed", "order.paid", "payment.refunded" -> new String[] {"n°7", "1999,98 €"};
                case "order.cancelled" -> new String[] {"n°7", "pas été payée à temps"};
                case "leave.approved" -> new String[] {"Amina", "congé annuel du 04/02/2030 au 08/02/2030", "5 jour(s)"};
                case "payroll.generated" -> new String[] {"Amina", "décembre 2026"};
                case "employee.created" -> new String[] {"Amina", "Comptable (Finance)", "01/12/2026"};
                case "employee.terminated" -> new String[] {"Amina", "30/06/2030"};
                default -> throw new AssertionError("No test for the contract " + contract);
            });
        });
    }
}
