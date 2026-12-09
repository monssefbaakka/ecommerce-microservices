package com.monssef.hrservice.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * One PostgreSQL and one RabbitMQ container for the integration tests, same images as
 * infra/docker-compose.yml. {@code @ServiceConnection} points spring.datasource.* and spring.rabbitmq.*
 * at them, so nothing to configure. And the clock a test may stop (a check-in at a given time).
 * The containers live as long as the Spring context, which every *IT class shares.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfig {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));
    }

    @Bean
    @ServiceConnection
    RabbitMQContainer rabbitContainer() {
        return new RabbitMQContainer(DockerImageName.parse("rabbitmq:4.1-management-alpine"));
    }

    // Wins over the clock of SchedulingConfig wherever a Clock is injected
    @Bean
    @Primary
    TestClock testClock() {
        return new TestClock();
    }
}
