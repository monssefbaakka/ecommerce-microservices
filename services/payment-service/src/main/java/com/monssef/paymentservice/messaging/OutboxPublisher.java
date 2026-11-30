package com.monssef.paymentservice.messaging;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Sends the events of the outbox to RabbitMQ, oldest first. An event counts as published once the broker
 * confirmed it and routed it to a queue at least; until then it is tried again, so none is lost. A crash
 * between the confirm and the commit sends it twice, with the same id: the consumers handle an id once.
 * Every instance runs it; a row taken by one is skipped by the others.
 */
@Slf4j
@Component
public class OutboxPublisher {

    private static final int BATCH_SIZE = 50;
    private static final Duration CONFIRM_TIMEOUT = Duration.ofSeconds(5);

    private final JdbcTemplate jdbcTemplate;
    private final RabbitTemplate rabbitTemplate;
    private final TransactionTemplate transactions;
    private final EventTracing tracing;
    private final Duration retention;

    public OutboxPublisher(JdbcTemplate jdbcTemplate, RabbitTemplate rabbitTemplate, TransactionTemplate transactions,
                           EventTracing tracing, MeterRegistry registry,
                           @Value("${outbox.retention}") Duration retention) {
        this.jdbcTemplate = jdbcTemplate;
        this.rabbitTemplate = rabbitTemplate;
        this.transactions = transactions;
        this.tracing = tracing;
        this.retention = retention;
        Gauge.builder("outbox.unpublished", this, OutboxPublisher::countUnpublished)
                .description("Events written but not published yet: rising means RabbitMQ is down or refuses them")
                .register(registry);
    }

    @Scheduled(initialDelayString = "${outbox.poll-interval}", fixedDelayString = "${outbox.poll-interval}")
    public void publishPending() {
        boolean more = true;
        while (more) {
            more = Boolean.TRUE.equals(transactions.execute(status -> publishBatch()));
        }
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    public void deletePublished() {
        jdbcTemplate.update("DELETE FROM outbox_events WHERE published_at < now() - make_interval(secs => ?)",
                (double) retention.toSeconds());
    }

    // true when there may be more events to publish right away
    private boolean publishBatch() {
        List<OutboxEvent> events = jdbcTemplate.query("""
                        SELECT seq, id, type, payload, trace_parent FROM outbox_events
                        WHERE published_at IS NULL AND next_attempt_at <= now()
                        ORDER BY seq LIMIT ? FOR UPDATE SKIP LOCKED
                        """,
                (rs, row) -> new OutboxEvent(rs.getLong("seq"), rs.getObject("id", UUID.class), rs.getString("type"),
                        rs.getString("payload"), rs.getString("trace_parent")),
                BATCH_SIZE);
        for (OutboxEvent event : events) {
            try {
                tracing.runIn(event.traceParent(), "publish " + event.type(), () -> send(event));
                jdbcTemplate.update("UPDATE outbox_events SET published_at = now() WHERE seq = ?", event.seq());
            } catch (AmqpConnectException e) {
                log.warn("RabbitMQ unreachable: events kept in the outbox, tried again on the next run");
                return false; // the next ones would fail the same way
            } catch (AmqpException e) {
                log.warn("Event {} {} not published, tried again later: {}", event.type(), event.id(), e.getMessage());
                // 2 s, 4 s, 8 s... 5 min at most: an event nobody can receive yet does not hold the others
                jdbcTemplate.update("UPDATE outbox_events SET attempts = attempts + 1, next_attempt_at = now() "
                        + "+ make_interval(secs => least(300, power(2, least(attempts + 1, 10)))) WHERE seq = ?", event.seq());
            }
        }
        return events.size() == BATCH_SIZE;
    }

    private void send(OutboxEvent event) {
        Message message = MessageBuilder.withBody(event.payload().getBytes(StandardCharsets.UTF_8))
                .setMessageId(event.id().toString())
                .setType(event.type())
                .setContentType("application/json")
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
        CorrelationData correlation = new CorrelationData(event.id().toString());
        rabbitTemplate.send(MessagingConfig.EXCHANGE, event.type(), message, correlation);
        try {
            CorrelationData.Confirm confirm =
                    correlation.getFuture().get(CONFIRM_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (!confirm.ack()) {
                throw new AmqpException("refused by RabbitMQ: " + confirm.reason());
            }
        } catch (TimeoutException | ExecutionException e) {
            throw new AmqpException("not confirmed by RabbitMQ", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AmqpException("interrupted", e);
        }
        if (correlation.getReturned() != null) {
            throw new AmqpException("no queue receives " + event.type() + " yet");
        }
    }

    private double countUnpublished() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE published_at IS NULL", Integer.class);
        return count == null ? 0 : count;
    }

    private record OutboxEvent(long seq, UUID id, String type, String payload, String traceParent) {
    }
}
