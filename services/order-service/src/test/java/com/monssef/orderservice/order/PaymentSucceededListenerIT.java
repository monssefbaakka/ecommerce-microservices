package com.monssef.orderservice.order;

import com.monssef.orderservice.messaging.MessagingConfig;
import com.monssef.orderservice.support.IntegrationTest;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Event payment.succeeded, published on a real RabbitMQ the way payment-service does
class PaymentSucceededListenerIT extends IntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired
    private RabbitTemplate rabbitTemplate;

    private long orderId;

    @BeforeEach
    void setUp() throws Exception {
        String user = userToken("john@example.com");
        addToCart(user, createProduct("iPhone 15", "999.99", 5), 1);
        orderId = placeOrder(user);
    }

    @Test
    void shouldPayTheOrderOnce_whenTheEventComesTwice() {
        UUID eventId = UUID.randomUUID();
        publish(eventId, 3);
        publish(eventId, 3);
        publish(UUID.randomUUID(), 4); // another payment, handled after the two above

        Awaitility.await().atMost(WAIT).until(() -> outboxTypes().contains("order.payment-rejected"));
        assertThat(outboxTypes()).containsExactly("order.placed", "order.paid", "order.payment-rejected");
        assertThat(jdbcTemplate.queryForMap("SELECT status, payment_id FROM orders WHERE id = ?", orderId))
                .containsEntry("status", "PAID").containsEntry("payment_id", 3L);
    }

    private void publish(UUID eventId, long paymentId) {
        String body = """
                {"paymentId": %d, "orderId": %d, "amount": 999.99, "userEmail": "unused field"}""".formatted(paymentId, orderId);
        rabbitTemplate.send(MessagingConfig.EXCHANGE, MessagingConfig.PAYMENT_SUCCEEDED,
                MessageBuilder.withBody(body.getBytes()).setMessageId(eventId.toString()).build());
    }
}
