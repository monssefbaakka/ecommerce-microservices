package com.monssef.paymentservice.messaging;

import com.monssef.paymentservice.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The outbox on PostgreSQL and a real RabbitMQ; the publisher never fires by itself in the tests
class OutboxPublisherIT extends IntegrationTest {

    @Autowired
    private Outbox outbox;

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    private final Queue queue = new Queue("test.outbox");

    @BeforeEach
    void bindAQueue() {
        amqpAdmin.declareQueue(queue);
        Binding binding = BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EXCHANGE)).with("test.known");
        amqpAdmin.declareBinding(binding);
    }

    @AfterEach
    void deleteTheQueue() {
        amqpAdmin.deleteQueue(queue.getName());
    }

    @Test
    void shouldPublishInOrderAndOnlyOnce() {
        append("test.known", Map.of("n", 1));
        append("test.known", Map.of("n", 2));

        publisher.publishPending();
        publisher.publishPending();

        Message first = rabbitTemplate.receive(queue.getName(), 10_000);
        Message second = rabbitTemplate.receive(queue.getName(), 10_000);
        assertThat(new String(first.getBody())).isEqualTo("{\"n\":1}");
        assertThat(new String(second.getBody())).isEqualTo("{\"n\":2}");
        assertThat(rabbitTemplate.receive(queue.getName(), 500)).isNull();
        assertThat(first.getMessageProperties().getMessageId()).isEqualTo(jdbcTemplate.queryForObject(
                "SELECT id::text FROM outbox_events ORDER BY seq LIMIT 1", String.class));
        assertThat(first.getMessageProperties().getType()).isEqualTo("test.known");
        assertThat(first.getMessageProperties().getReceivedDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(unpublished()).isZero();
    }

    @Test
    void shouldKeepAnEventNoQueueReceivesYet_withoutHoldingTheOthers() {
        append("test.unknown", Map.of());
        append("test.known", Map.of());

        publisher.publishPending();

        assertThat(rabbitTemplate.receive(queue.getName(), 10_000)).isNotNull();
        assertThat(unpublished()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT attempts FROM outbox_events WHERE type = 'test.unknown'"
                + " AND next_attempt_at > now()", Integer.class)).isEqualTo(1);

        // its queue exists at last, and the delay is over
        amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EXCHANGE)).with("test.unknown"));
        jdbcTemplate.update("UPDATE outbox_events SET next_attempt_at = now()");
        publisher.publishPending();

        assertThat(rabbitTemplate.receive(queue.getName(), 10_000)).isNotNull();
        assertThat(unpublished()).isZero();
    }

    @Test
    void shouldPublishNothing_whenTheChangeIsRolledBack() {
        transactions.executeWithoutResult(status -> {
            outbox.append("test.known", Map.of());
            status.setRollbackOnly();
        });

        publisher.publishPending();

        assertThat(rabbitTemplate.receive(queue.getName(), 500)).isNull();
    }

    @Test
    void append_shouldRefuseToRunOutsideATransaction() {
        assertThatThrownBy(() -> outbox.append("test.known", Map.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void deletePublished_shouldKeepRecentAndUnpublishedEvents() {
        append("test.known", Map.of());
        append("test.known", Map.of());
        append("test.known", Map.of());
        jdbcTemplate.update("UPDATE outbox_events SET published_at = now() - interval '8 days' WHERE seq = 1");
        jdbcTemplate.update("UPDATE outbox_events SET published_at = now() WHERE seq = 2");

        publisher.deletePublished();

        assertThat(jdbcTemplate.queryForList("SELECT seq FROM outbox_events ORDER BY seq", Long.class))
                .containsExactly(2L, 3L);
    }

    private void append(String type, Object payload) {
        transactions.executeWithoutResult(status -> outbox.append(type, payload));
    }

    private int unpublished() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM outbox_events WHERE published_at IS NULL", Integer.class);
    }
}
