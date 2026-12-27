package com.monssef.notificationservice;

import com.monssef.notificationservice.config.MessagingConfig;
import com.monssef.notificationservice.support.ContainersConfig;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole service: events published on a real RabbitMQ the way the other services do, emails read back from
 * Mailpit. Skipped, not failed, without Docker.
 */
@SpringBootTest(properties = {"eureka.client.enabled=false", "notifications.email-enabled=true"})
@AutoConfigureMockMvc
@AutoConfigureMetrics // without it, no Prometheus endpoint in the tests
@Import(ContainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class NotificationIT {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MockMvc mockMvc;

    @Value("${test.mailpit-url}")
    private String mailpit;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void clean() throws Exception {
        jdbcTemplate.execute("TRUNCATE notifications");
        http.send(HttpRequest.newBuilder(URI.create(mailpit + "/api/v1/messages")).DELETE().build(),
                HttpResponse.BodyHandlers.discarding());
    }

    @Test
    void shouldSendOneEmailPerEvent_evenDeliveredTwice() throws Exception {
        UUID eventId = UUID.randomUUID();
        String placed = "{\"orderId\": 7, \"userEmail\": \"john@example.com\", \"total\": 1999.98, \"paymentId\": null}";

        publish(eventId, "order.placed", placed);
        publish(eventId, "order.placed", placed);
        publish(UUID.randomUUID(), "payment.refunded", "{\"orderId\": 8, \"userEmail\": \"jane@example.com\", \"amount\": 19.90}");

        Awaitility.await().atMost(WAIT).until(() -> inbox().get("total").asInt() >= 2);
        JsonNode messages = inbox().get("messages"); // newest first
        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).get("Subject").asString()).isEqualTo("Paiement de la commande n°8 remboursé");
        assertThat(messages.get(0).at("/To/0/Address").asString()).isEqualTo("jane@example.com");
        assertThat(messages.get(1).get("Subject").asString()).isEqualTo("Commande n°7 enregistrée");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notifications", Integer.class)).isEqualTo(2);
    }

    @Test
    void shouldEmailTheEmployee_whenHrServiceApprovesTheirLeave() throws Exception {
        publish(UUID.randomUUID(), "leave.approved", """
                {"leaveRequestId": 3, "employeeId": 4, "employeeNumber": "E-2", "employeeEmail": "amina@example.com",
                 "employeeFirstName": "Amina", "leaveTypeCode": "ANNUAL", "leaveTypeName": "Congé annuel",
                 "startDate": "2030-02-04", "endDate": "2030-02-08", "daysCount": 5, "reviewedBy": "manager@example.com"}
                """);

        Awaitility.await().atMost(WAIT).until(() -> inbox().get("total").asInt() == 1);
        JsonNode message = inbox().get("messages").get(0);
        assertThat(message.get("Subject").asString()).isEqualTo("Congé approuvé du 04/02/2030 au 08/02/2030");
        assertThat(message.at("/To/0/Address").asString()).isEqualTo("amina@example.com");
    }

    @Test
    void shouldEmailTheEmployee_whenHrServiceGeneratesTheirPayslip() throws Exception {
        publish(UUID.randomUUID(), "payroll.generated", """
                {"payslipId": 9, "employeeId": 4, "employeeNumber": "E-2", "employeeEmail": "amina@example.com",
                 "employeeFirstName": "Amina", "year": 2026, "month": 12}
                """);

        Awaitility.await().atMost(WAIT).until(() -> inbox().get("total").asInt() == 1);
        JsonNode message = inbox().get("messages").get(0);
        assertThat(message.get("Subject").asString()).isEqualTo("Bulletin de paie de décembre 2026");
        assertThat(message.at("/To/0/Address").asString()).isEqualTo("amina@example.com");
    }

    @Test
    void shouldWelcomeTheEmployee_andTellThemTheirLastDay_whenHrServiceCreatesAndTerminatesThem() throws Exception {
        publish(UUID.randomUUID(), "employee.created", """
                {"eventVersion": 1, "employeeId": 4, "employeeNumber": "E-2", "employeeEmail": "amina@example.com",
                 "employeeFirstName": "Amina", "employeeLastName": "Benali", "hireDate": "2026-12-01", "positionId": 3,
                 "positionTitle": "Comptable", "departmentId": 1, "departmentName": "Finance", "managerId": null}
                """);
        publish(UUID.randomUUID(), "employee.terminated", """
                {"eventVersion": 1, "employeeId": 4, "employeeNumber": "E-2", "employeeEmail": "amina@example.com",
                 "employeeFirstName": "Amina", "employeeLastName": "Benali", "terminationDate": "2030-06-30"}
                """);

        Awaitility.await().atMost(WAIT).until(() -> inbox().get("total").asInt() == 2);
        assertThat(inbox().get("messages").valueStream().map(message -> message.get("Subject").asString()))
                .containsExactlyInAnyOrder("Bienvenue ! Votre arrivée le 01/12/2026", "Votre départ le 30/06/2030");
    }

    @Test
    void shouldSendAnUnreadableEventToTheDeadLetterQueue_andGoOnWithTheNext() throws Exception {
        publish(UUID.randomUUID(), "order.paid", "{\"orderId\": 7}"); // nobody to write to
        publish(UUID.randomUUID(), "order.paid", "{\"orderId\": 8, \"userEmail\": \"john@example.com\", \"total\": 10}");

        Message dead = rabbitTemplate.receive(MessagingConfig.QUEUE + ".dlq", WAIT.toMillis());
        assertThat(dead).isNotNull();
        Awaitility.await().atMost(WAIT).until(() -> inbox().get("total").asInt() == 1);
    }

    // What infra/dlq.sh does once the cause is fixed: straight to the queue, its name as the routing key
    @Test
    void shouldSendTheEmail_whenTheEventIsReplayedFromTheDeadLetterQueue() throws Exception {
        rabbitTemplate.send("", MessagingConfig.QUEUE, MessageBuilder
                .withBody("{\"orderId\": 9, \"userEmail\": \"john@example.com\", \"total\": 10}".getBytes())
                .setMessageId(UUID.randomUUID().toString()).setType("order.paid").build());

        Awaitility.await().atMost(WAIT).until(() -> inbox().get("total").asInt() == 1);
        assertThat(inbox().at("/messages/0/Subject").asString()).isEqualTo("Commande n°9 payée");
    }

    @Test
    void http_shouldOnlyGiveTheHealthAndTheMetrics() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/prometheus").with(httpBasic("prometheus", "metrics-dev-only")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("emails_sent_total{")));
        mockMvc.perform(get("/notifications")).andExpect(status().isForbidden());
    }

    private JsonNode inbox() throws Exception {
        return objectMapper.readTree(http.send(HttpRequest.newBuilder(URI.create(mailpit + "/api/v1/messages")).build(),
                HttpResponse.BodyHandlers.ofString()).body());
    }

    private void publish(UUID eventId, String type, String body) {
        rabbitTemplate.send(MessagingConfig.EXCHANGE, type,
                MessageBuilder.withBody(body.getBytes()).setMessageId(eventId.toString()).setType(type).build());
    }
}
