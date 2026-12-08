package com.monssef.hrservice.messaging;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The exchange hr-service publishes to. hr-service reads no queue: each service that reads its events declares
 * its own queue and binds it. Declared on the broker on connection: the same declaration in every service.
 */
@Configuration
public class MessagingConfig {

    public static final String EXCHANGE = "ecommerce.events";

    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EXCHANGE);
    }
}
