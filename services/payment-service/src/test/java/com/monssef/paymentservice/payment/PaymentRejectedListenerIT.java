package com.monssef.paymentservice.payment;

import com.monssef.paymentservice.messaging.MessagingConfig;
import com.monssef.paymentservice.support.IntegrationTest;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Event order.payment-rejected, published on a real RabbitMQ the way order-service does
class PaymentRejectedListenerIT extends IntegrationTest {

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Test
    void shouldRefundTheCardOnce_whenTheEventComesTwice() throws Exception {
        String user = userToken("john@example.com");
        long first = pay(user);
        long second = pay(user);

        publish(first);
        publish(first);
        publish(second); // handled after the two above

        Awaitility.await().atMost(Duration.ofSeconds(30)).until(() -> paymentStatus(second).equals("REFUNDED"));
        assertThat(paymentStatus(first)).isEqualTo("REFUNDED");
        assertThat(charges()).containsExactly("REFUNDED", "REFUNDED");
        assertThat(outboxTypes()).containsExactly("payment.succeeded", "payment.succeeded", "payment.refunded", "payment.refunded");
        assertThat(lastEvent("payment.refunded").get("reason").asString()).isEqualTo("order is CANCELLED");
        assertThat(lastEvent("payment.refunded").get("userEmail").asString()).isEqualTo("john@example.com");
    }

    private long pay(String user) throws Exception {
        return body(mockMvc.perform(pay(user, createOrder("john@example.com", "19.90"), CARD))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();
    }

    private void publish(long paymentId) {
        String body = """
                {"paymentId": %d, "orderId": 1, "reason": "order is CANCELLED", "more": "unused field"}""".formatted(paymentId);
        rabbitTemplate.send(MessagingConfig.EXCHANGE, MessagingConfig.PAYMENT_REJECTED,
                MessageBuilder.withBody(body.getBytes()).setMessageId(UUID.randomUUID().toString()).build());
    }
}
