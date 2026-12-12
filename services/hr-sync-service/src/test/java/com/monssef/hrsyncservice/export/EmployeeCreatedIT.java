package com.monssef.hrsyncservice.export;

import com.monssef.hrsyncservice.messaging.MessagingConfig;
import com.monssef.hrsyncservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * employee.created through a real RabbitMQ: the new employee written to SAP when SAP lacks them, once even if the
 * event comes twice, never when SAP already has them (an employee hr-service got from the import).
 */
class EmployeeCreatedIT extends IntegrationTest {

    private static final String EVENT = """
            {"eventVersion":1,"employeeId":12,"employeeNumber":"E010","employeeEmail":"nadia@example.com",
             "employeeFirstName":"Nadia","employeeLastName":"Alaoui","hireDate":"2026-12-14",
             "positionId":3,"positionTitle":"Comptable","departmentId":2,"departmentName":"Finance",
             "managerId":1,"departmentCode":"FIN","managerEmployeeNumber":"E001"}
            """;

    @Autowired
    private RabbitTemplate rabbit;

    @Test
    void aNewEmployee_shouldBeWrittenToSap_whenSapLacksThem() {
        SAP.stubFor(get(urlPathEqualTo("/odata/v2/User('E010')")).willReturn(notFound()));
        SAP.stubFor(post(urlPathEqualTo("/odata/v2/upsert")).willReturn(okJson("{\"d\":[{\"key\":\"User/userId=E010\",\"status\":\"OK\"}]}")));

        publish(UUID.randomUUID());

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                SAP.verify(1, postRequestedFor(urlPathEqualTo("/odata/v2/upsert"))
                        .withHeader("Authorization", equalTo("Bearer it-token"))
                        .withRequestBody(matchingJsonPath("$[0].__metadata.uri", equalTo("User('E010')")))
                        .withRequestBody(matchingJsonPath("$[3].department", equalTo("FIN")))
                        .withRequestBody(matchingJsonPath("$[3].managerId", equalTo("E001")))
                        .withRequestBody(matchingJsonPath("$[3].company", equalTo("MOCKCO")))));
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(jdbcTemplate.queryForMap(
                "SELECT direction, trigger_type, triggered_by, status, created_count FROM sync_log"))
                .containsEntry("direction", "HR_TO_SAP")
                .containsEntry("trigger_type", "EVENT")
                .containsEntry("triggered_by", "E010")
                .containsEntry("status", "SUCCESS")
                .containsEntry("created_count", 1));
    }

    @Test
    void theSameEventDeliveredTwice_shouldBeWrittenOnce() {
        SAP.stubFor(get(urlPathEqualTo("/odata/v2/User('E010')")).willReturn(notFound()));
        SAP.stubFor(post(urlPathEqualTo("/odata/v2/upsert")).willReturn(okJson("{\"d\":[{\"key\":\"User/userId=E010\",\"status\":\"OK\"}]}")));
        UUID eventId = UUID.randomUUID();

        publish(eventId);
        publish(eventId);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM processed_events", Integer.class)).isEqualTo(1));
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                SAP.verify(1, postRequestedFor(urlPathEqualTo("/odata/v2/upsert"))));
    }

    @Test
    void anEmployeeSapAlreadyHas_shouldNotBeWrittenBack() {
        SAP.stubFor(get(urlPathEqualTo("/odata/v2/User('E010')")).willReturn(okJson("{\"d\":{\"userId\":\"E010\"}}")));

        publish(UUID.randomUUID());

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(jdbcTemplate.queryForList("SELECT skipped_count FROM sync_log", Integer.class)).containsExactly(1));
        SAP.verify(0, postRequestedFor(urlPathEqualTo("/odata/v2/upsert")));
    }

    private void publish(UUID eventId) {
        MessageProperties properties = new MessageProperties();
        properties.setMessageId(eventId.toString());
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        Message message = MessageBuilder.withBody(EVENT.getBytes(StandardCharsets.UTF_8)).andProperties(properties).build();
        rabbit.send(MessagingConfig.EXCHANGE, MessagingConfig.EMPLOYEE_CREATED, message);
    }
}
