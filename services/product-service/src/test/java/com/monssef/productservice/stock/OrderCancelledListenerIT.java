package com.monssef.productservice.stock;

import com.monssef.productservice.messaging.MessagingConfig;
import com.monssef.productservice.stock.dto.StockLine;
import com.monssef.productservice.support.IntegrationTest;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Event order.cancelled, published on a real RabbitMQ the way order-service does
class OrderCancelledListenerIT extends IntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private StockService stockService;

    private long iphone;

    @BeforeEach
    void setUp() throws Exception {
        iphone = createProduct(adminToken(), createCategory(adminToken(), "Phones"), "iPhone 15", "999.99", 5);
    }

    @Test
    void shouldGiveTheReservationBack() {
        UUID reservationId = UUID.randomUUID();
        stockService.reserve(reservationId, List.of(new StockLine(iphone, 2)));

        publish(UUID.randomUUID(), """
                {"orderId": 1, "reservationId": "%s", "userEmail": "unused field", "items": []}""".formatted(reservationId));

        awaitStock(5);
    }

    @Test
    void shouldGiveTheLinesBackOnce_whenTheOrderHasNoReservationAndTheEventComesTwice() {
        UUID eventId = UUID.randomUUID();
        String event = """
                {"orderId": 1, "reservationId": null, "items": [{"productId": %d, "quantity": 2}]}""".formatted(iphone);

        publish(eventId, event);
        publish(eventId, event);
        publish(UUID.randomUUID(), event); // another event: handled after the two above

        awaitStock(9); // 5 + 2 + 2, not 5 + 2 + 2 + 2
        Awaitility.await().during(Duration.ofSeconds(1)).atMost(WAIT).until(() -> stockOf(iphone) == 9);
    }

    @Test
    void shouldSendAnUnreadableEventToTheDeadLetterQueue() {
        publish(UUID.randomUUID(), "not json");

        Message dead = rabbitTemplate.receive(MessagingConfig.ORDER_CANCELLED_QUEUE + ".dlq", WAIT.toMillis());
        assertThat(dead).isNotNull();
        assertThat(new String(dead.getBody())).isEqualTo("not json");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM processed_events", Integer.class)).isZero();
    }

    private void publish(UUID eventId, String body) {
        rabbitTemplate.send(MessagingConfig.EXCHANGE, MessagingConfig.ORDER_CANCELLED,
                MessageBuilder.withBody(body.getBytes())
                        .setMessageId(eventId.toString())
                        .setContentType("application/json")
                        .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                        .build());
    }

    private void awaitStock(int expected) {
        Awaitility.await().atMost(WAIT).until(() -> stockOf(iphone) == expected);
    }

    private int stockOf(long productId) {
        return jdbcTemplate.queryForObject("SELECT stock FROM products WHERE id = ?", Integer.class, productId);
    }
}
