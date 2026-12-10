package com.monssef.notificationservice.notification;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Set;

// The email of each event, in French like the shop. Reads only the fields it needs: the events can get more
@Component
public class EmailComposer {

    private static final String ORDER_PLACED = "order.placed";
    private static final String ORDER_PAID = "order.paid";
    private static final String ORDER_CANCELLED = "order.cancelled";
    private static final String PAYMENT_REFUNDED = "payment.refunded";
    private static final String LEAVE_APPROVED = "leave.approved"; // from hr-service
    private static final String PAYROLL_GENERATED = "payroll.generated"; // from hr-service
    private static final String EMPLOYEE_CREATED = "employee.created"; // from hr-service
    private static final String EMPLOYEE_TERMINATED = "employee.terminated"; // from hr-service

    // The version of the employee events this composer reads: another one may have changed a field it relies on
    private static final int EMPLOYEE_EVENT_VERSION = 1;

    // The events about an order, to the customer
    static final Set<String> ORDER_TYPES = Set.of(ORDER_PLACED, ORDER_PAID, ORDER_CANCELLED, PAYMENT_REFUNDED);

    public static final Set<String> TYPES = Set.of(ORDER_PLACED, ORDER_PAID, ORDER_CANCELLED, PAYMENT_REFUNDED,
            LEAVE_APPROVED, PAYROLL_GENERATED, EMPLOYEE_CREATED, EMPLOYEE_TERMINATED);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public Email compose(String type, JsonNode event) {
        return switch (type) {
            case LEAVE_APPROVED -> leaveApproved(event);
            case PAYROLL_GENERATED -> payrollGenerated(event);
            case EMPLOYEE_CREATED -> employeeCreated(event);
            case EMPLOYEE_TERMINATED -> employeeTerminated(event);
            default -> orderEmail(type, event);
        };
    }

    // To the new employee: welcome, the day they start, their onboarding checklist is in the HR module
    private Email employeeCreated(JsonNode event) {
        requireEmployeeEventVersion(EMPLOYEE_CREATED, event);
        String to = event.required("employeeEmail").asString();
        String hireDate = date(event.required("hireDate"));
        String position = event.path("positionTitle").asString("");
        String department = event.path("departmentName").asString("");
        String role = position.isBlank() ? "" : " au poste de " + position
                + (department.isBlank() ? "" : " (" + department + ")");
        return new Email(to, "Bienvenue ! Votre arrivée le " + hireDate, """
                Bonjour%s,

                Bienvenue ! Votre arrivée%s est prévue le %s.
                Les étapes de votre accueil sont dans votre espace RH.
                """.formatted(greeting(event), role, hireDate));
    }

    // To the employee who leaves: their last day, the HR service sees to the rest
    private Email employeeTerminated(JsonNode event) {
        requireEmployeeEventVersion(EMPLOYEE_TERMINATED, event);
        String to = event.required("employeeEmail").asString();
        String lastDay = date(event.required("terminationDate"));
        return new Email(to, "Votre départ le " + lastDay, """
                Bonjour%s,

                Votre départ est enregistré : votre dernier jour dans l'entreprise est le %s.
                Le service RH vous accompagne pour les dernières formalités (matériel, accès, solde de tout compte).
                """.formatted(greeting(event), lastDay));
    }

    // A version this composer does not know goes to the dead letter queue rather than send a wrong email
    private static void requireEmployeeEventVersion(String type, JsonNode event) {
        int version = event.path("eventVersion").asInt(0);
        if (version != EMPLOYEE_EVENT_VERSION) {
            throw new IllegalArgumentException("Unsupported version %d of %s".formatted(version, type));
        }
    }

    private static String greeting(JsonNode event) {
        String firstName = event.path("employeeFirstName").asString("");
        return firstName.isBlank() ? "" : " " + firstName;
    }

    // To the employee: their payslip is ready. The event holds no amount: the payslip is read in the HR module
    private Email payrollGenerated(JsonNode event) {
        String to = event.required("employeeEmail").asString();
        String month = Month.of(event.required("month").asInt()).getDisplayName(TextStyle.FULL, Locale.FRENCH);
        String period = month + " " + event.required("year").asInt();
        String firstName = event.path("employeeFirstName").asString("");
        return new Email(to, "Bulletin de paie de " + period, """
                Bonjour%s,

                Votre bulletin de paie de %s est disponible dans votre espace RH.
                """.formatted(firstName.isBlank() ? "" : " " + firstName, period));
    }

    // To the employee: the days off and how many working days their balance gave
    private Email leaveApproved(JsonNode event) {
        String to = event.required("employeeEmail").asString();
        String start = date(event.required("startDate"));
        String end = date(event.required("endDate"));
        String firstName = event.path("employeeFirstName").asString("");
        return new Email(to, "Congé approuvé du %s au %s".formatted(start, end), """
                Bonjour%s,

                Votre demande de %s du %s au %s est approuvée : %d jour(s) ouvré(s) décompté(s).
                Bon congé !
                """.formatted(firstName.isBlank() ? "" : " " + firstName,
                event.path("leaveTypeName").asString("congé").toLowerCase(Locale.FRENCH), start, end,
                event.required("daysCount").asInt()));
    }

    private Email orderEmail(String type, JsonNode event) {
        String to = event.required("userEmail").asString();
        long order = event.required("orderId").asLong();
        return switch (type) {
            case ORDER_PLACED -> new Email(to, "Commande n°%d enregistrée".formatted(order), """
                    Bonjour,

                    Votre commande n°%d d'un montant de %s est enregistrée et ses articles sont réservés.
                    Il ne reste qu'à la payer : sans paiement, elle est annulée d'elle-même.
                    """.formatted(order, price(event.required("total"))));
            case ORDER_PAID -> new Email(to, "Commande n°%d payée".formatted(order), """
                    Bonjour,

                    Nous avons bien reçu votre paiement de %s pour la commande n°%d. Merci !
                    """.formatted(price(event.required("total")), order));
            case ORDER_CANCELLED -> new Email(to, "Commande n°%d annulée".formatted(order), """
                    Bonjour,

                    Votre commande n°%d est annulée%s.
                    """.formatted(order, "EXPIRED".equals(event.path("reason").asString(""))
                    ? " : elle n'a pas été payée à temps" : ", comme vous l'avez demandé"));
            case PAYMENT_REFUNDED -> new Email(to, "Paiement de la commande n°%d remboursé".formatted(order), """
                    Bonjour,

                    Votre paiement de %s pour la commande n°%d est remboursé : la commande ne pouvait plus être payée.
                    """.formatted(price(event.required("amount")), order));
            default -> throw new IllegalArgumentException("No email for the event " + type);
        };
    }

    private static String date(JsonNode isoDate) {
        return LocalDate.parse(isoDate.asString()).format(DATE);
    }

    private static String price(JsonNode amount) {
        BigDecimal value = amount.decimalValue().setScale(2, RoundingMode.HALF_UP);
        return value.toPlainString().replace('.', ',') + " €";
    }
}
