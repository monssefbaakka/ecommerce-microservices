package com.monssef.productservice.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The queue of product-service, bound to the exchange every service publishes its events to. An event that
 * keeps failing goes to the dead letter queue (.dlq), where it stays until someone looks at it.
 * Declared on the broker on connection: the exchange is the same declaration in every service.
 */
@Configuration
public class MessagingConfig {

    public static final String EXCHANGE = "ecommerce.events";
    public static final String ORDER_CANCELLED = "order.cancelled";
    public static final String ORDER_CANCELLED_QUEUE = "product-service.order-cancelled";

    @Bean
    Declarables topology() {
        TopicExchange exchange = new TopicExchange(EXCHANGE);
        Queue queue = QueueBuilder.durable(ORDER_CANCELLED_QUEUE)
                .deadLetterExchange("") // the default exchange: the routing key is the queue name
                .deadLetterRoutingKey(ORDER_CANCELLED_QUEUE + ".dlq")
                .build();
        Binding binding = BindingBuilder.bind(queue).to(exchange).with(ORDER_CANCELLED);
        return new Declarables(exchange, queue, binding, QueueBuilder.durable(ORDER_CANCELLED_QUEUE + ".dlq").build());
    }
}
