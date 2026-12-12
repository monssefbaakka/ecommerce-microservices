package com.monssef.hrsyncservice.sap;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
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
        return builder.requestFactory(requestFactory(properties)).build();
    }

    /**
     * The JDK client with the timeouts of application.yml, in HTTP/1.1: SuccessFactors serves OData over it, and the
     * JDK would otherwise try to upgrade a plain http:// connection to HTTP/2 (h2c), which the WireMock of the
     * profile mock cancels on a request with a body.
     */
    public static ClientHttpRequestFactory requestFactory(SapProperties properties) {
        return ClientHttpRequestFactoryBuilder.jdk()
                .withHttpClientCustomizer(client -> client.version(HttpClient.Version.HTTP_1_1))
                .build(HttpClientSettings.defaults().withTimeouts(properties.connectTimeout(), properties.readTimeout()));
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
