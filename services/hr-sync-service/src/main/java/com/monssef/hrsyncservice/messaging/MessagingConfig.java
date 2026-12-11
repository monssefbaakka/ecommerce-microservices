package com.monssef.hrsyncservice.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The queue hr-sync-service reads: the new employees of hr-service, to write into SAP. An event that keeps failing
 * (SAP down for longer than the retries, an employee SAP refuses) goes to the dead letter queue (.dlq), where it
 * stays until someone looks at it. Declared on the broker on connection: the exchange is the same declaration in
 * every service.
 */
@Configuration
public class MessagingConfig {

    public static final String EXCHANGE = "ecommerce.events";
    public static final String EMPLOYEE_CREATED = "employee.created";
    public static final String EMPLOYEE_CREATED_QUEUE = "hr-sync-service.employee-created";

    @Bean
    Declarables topology() {
        TopicExchange exchange = new TopicExchange(EXCHANGE);
        Queue queue = QueueBuilder.durable(EMPLOYEE_CREATED_QUEUE)
                .deadLetterExchange("") // the default exchange: the routing key is the queue name
                .deadLetterRoutingKey(EMPLOYEE_CREATED_QUEUE + ".dlq")
                .build();
        Binding binding = BindingBuilder.bind(queue).to(exchange).with(EMPLOYEE_CREATED);
        return new Declarables(exchange, queue, binding, QueueBuilder.durable(EMPLOYEE_CREATED_QUEUE + ".dlq").build());
    }
}
