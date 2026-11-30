package com.monssef.orderservice.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The exchange order-service publishes to, and the queue it reads. An event that keeps failing goes to the
 * dead letter queue (.dlq), where it stays until someone looks at it.
 * Declared on the broker on connection: the exchange is the same declaration in every service.
 */
@Configuration
public class MessagingConfig {

    public static final String EXCHANGE = "ecommerce.events";
    public static final String PAYMENT_SUCCEEDED = "payment.succeeded";
    public static final String PAYMENT_SUCCEEDED_QUEUE = "order-service.payment-succeeded";

    @Bean
    Declarables topology() {
        TopicExchange exchange = new TopicExchange(EXCHANGE);
        Queue queue = QueueBuilder.durable(PAYMENT_SUCCEEDED_QUEUE)
                .deadLetterExchange("") // the default exchange: the routing key is the queue name
                .deadLetterRoutingKey(PAYMENT_SUCCEEDED_QUEUE + ".dlq")
                .build();
        Binding binding = BindingBuilder.bind(queue).to(exchange).with(PAYMENT_SUCCEEDED);
        return new Declarables(exchange, queue, binding, QueueBuilder.durable(PAYMENT_SUCCEEDED_QUEUE + ".dlq").build());
    }
}
