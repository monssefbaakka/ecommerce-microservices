package com.monssef.hrsyncservice.sap;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.time.Clock;

/**
 * The HTTP client of SAP SuccessFactors and what goes around it. The RestClient comes from the builder of Spring
 * Boot: each call is observed (a span in Zipkin, an http.client.requests metric), with the timeouts of sap in
 * application.yml instead of none.
 */
@Configuration
@EnableConfigurationProperties(SapProperties.class)
public class SapConfig {

    @Bean
    RestClient sapRestClient(RestClient.Builder builder, SapProperties properties) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withTimeouts(properties.connectTimeout(), properties.readTimeout());
        return builder
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(settings))
                .build();
    }

    @Bean
    SapCalls sapCalls(CircuitBreakerRegistry breakers, RetryRegistry retries) {
        return new SapCalls(breakers.circuitBreaker("sap"), retries.retry("sap"));
    }

    @Bean
    SapTokenProvider sapTokenProvider(RestClient sapRestClient, SapProperties properties, Clock clock) {
        return new SapTokenProvider(sapRestClient, properties, clock);
    }

    @Bean
    SapClient sapClient(RestClient sapRestClient, SapTokenProvider tokens, SapCalls calls, SapProperties properties) {
        return new SapClient(sapRestClient, tokens, calls, properties);
    }
}
