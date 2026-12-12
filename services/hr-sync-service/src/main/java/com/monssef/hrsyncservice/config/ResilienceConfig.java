package com.monssef.hrsyncservice.config;

import com.monssef.hrsyncservice.client.RemoteCalls;
import com.monssef.hrsyncservice.hr.HrClient;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The circuit breaker and the retries of hr-service, set under resilience4j in application.yml.
 * The registries come from the Resilience4j starter and build each instance from its yml entry.
 */
@Configuration
public class ResilienceConfig {

    @Bean
    RemoteCalls hrServiceCalls(CircuitBreakerRegistry breakers, RetryRegistry retries) {
        return new RemoteCalls(HrClient.SERVICE, breakers.circuitBreaker("hr-service"), retries.retry("hr-service"));
    }
}
