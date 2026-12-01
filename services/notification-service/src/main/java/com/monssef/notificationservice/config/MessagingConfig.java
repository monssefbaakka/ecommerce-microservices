package com.monssef.notificationservice.config;

import com.monssef.notificationservice.notification.EmailComposer;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * The queue of notification-service, bound to the events that send an email. An event that keeps failing goes
 * to the dead letter queue (.dlq), where it stays until someone looks at it.
 * Declared on the broker on connection: the exchange is the same declaration in every service.
 */
@Configuration
public class MessagingConfig {

    public static final String EXCHANGE = "ecommerce.events";
    public static final String QUEUE = "notification-service.events";

    @Bean
    Declarables topology() {
        TopicExchange exchange = new TopicExchange(EXCHANGE);
        Queue queue = QueueBuilder.durable(QUEUE)
                .deadLetterExchange("") // the default exchange: the routing key is the queue name
                .deadLetterRoutingKey(QUEUE + ".dlq")
                .build();
        List<Declarable> declarables = new ArrayList<>(List.of(exchange, queue, QueueBuilder.durable(QUEUE + ".dlq").build()));
        EmailComposer.TYPES.forEach(type -> declarables.add(BindingBuilder.bind(queue).to(exchange).with(type)));
        return new Declarables(declarables);
    }
}
