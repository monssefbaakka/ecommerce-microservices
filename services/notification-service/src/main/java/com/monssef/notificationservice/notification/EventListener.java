package com.monssef.notificationservice.notification;

import com.monssef.notificationservice.config.MessagingConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

/**
 * One email per event. The row is written first and committed once the email is sent: an event delivered again
 * finds it and sends nothing, a failed sending rolls it back and is tried again. Only a crash between the two
 * sends an email twice: SMTP takes no idempotency key.
 */
@Component
@RequiredArgsConstructor
public class EventListener {

    private final EmailComposer composer;
    private final EmailSender sender;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = MessagingConfig.QUEUE)
    @Transactional
    public void onEvent(Message message) {
        // Not the routing key: an event replayed from the dead letter queue comes with the name of the queue there
        String type = message.getMessageProperties().getType();
        UUID eventId = UUID.fromString(message.getMessageProperties().getMessageId());
        Email email = composer.compose(type, objectMapper.readTree(message.getBody()));
        int inserted = jdbcTemplate.update("INSERT INTO notifications (event_id, type, recipient, subject, created_at) "
                + "VALUES (?, ?, ?, ?, now()) ON CONFLICT (event_id) DO NOTHING", eventId, type, email.to(), email.subject());
        if (inserted == 1) {
            sender.send(email);
        }
    }
}
