package com.monssef.hrsyncservice.export;

import com.monssef.hrsyncservice.messaging.MessagingConfig;
import com.monssef.hrsyncservice.messaging.ProcessedEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

/**
 * employee.created of hr-service. The event id is recorded in the same transaction: delivered twice, it is sent to
 * SAP once. A failure rolls it back, and the event is tried again (5 attempts, application.yml), then kept in the
 * dead letter queue. Sent again after a failure that happened once SAP had it, it finds the User there and stops.
 */
@Component
@RequiredArgsConstructor
public class EmployeeCreatedListener {

    private final ProcessedEvents processedEvents;
    private final NewHireExport export;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = MessagingConfig.EMPLOYEE_CREATED_QUEUE)
    @Transactional
    public void onEmployeeCreated(Message message) {
        if (processedEvents.isFirstDelivery(UUID.fromString(message.getMessageProperties().getMessageId()))) {
            // The fields of the event it does not read are ignored (the default of Jackson 3 and Spring Boot)
            export.send(objectMapper.readValue(message.getBody(), EmployeeCreated.class));
        }
    }
}
