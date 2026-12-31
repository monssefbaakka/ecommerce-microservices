package com.monssef.gateway;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * /actuator/prometheus as the Prometheus container reads it: the scraper account only, and in it what the gateway
 * answers itself, which no service sees: 429 (rate limit), 503 (service down), 504 (service too slow). The names
 * and labels checked here are the ones infra/prometheus/alerts.yml and the Grafana dashboard query.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false",
                "AUTH_RATE_LIMIT_CAPACITY=1",
                "AUTH_RATE_LIMIT_PERIOD=1h",
                "spring.cloud.gateway.server.webflux.httpclient.response-timeout=500ms"})
@AutoConfigureWebTestClient
// The tests only keep an in-memory registry unless asked: without it there is no Prometheus endpoint
@AutoConfigureMetrics
class GatewayMetricsTest {

    private static final String SCRAPER = "prometheus";
    private static final String SCRAPER_PASSWORD = "metrics-dev-only";

    private static final StubService AUTH_SERVICE = new StubService("auth");
    private static final StubService PRODUCT_SERVICE = new StubService("product");

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void downstreamServices(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.auth-service[0].uri", AUTH_SERVICE::url);
        registry.add("spring.cloud.discovery.client.simple.instances.product-service[0].uri", PRODUCT_SERVICE::url);
    }

    @AfterAll
    static void stopStubs() {
        AUTH_SERVICE.close();
        PRODUCT_SERVICE.close();
    }

    @Test
    void scrape_shouldCountTheAnswersOfEachRouteByStatus() {
        client.get().uri("/api/products").exchange().expectStatus().isOk();
        client.get().uri("/api/products?delay=3000").exchange().expectStatus().isEqualTo(504);
        client.get().uri("/api/cart").exchange().expectStatus().isEqualTo(503); // order-service: no instance
        client.post().uri("/api/auth/login").exchange().expectStatus().isOk();
        client.post().uri("/api/auth/login").exchange().expectStatus().isEqualTo(429);

        String metrics = scrape();

        assertCounted(metrics, "product-service", 200);
        assertCounted(metrics, "product-service", 504);
        assertCounted(metrics, "order-service", 503);
        assertCounted(metrics, "auth-service", 200);
        assertCounted(metrics, "auth-service", 429);
        assertThat(metrics)
                .contains("jvm_memory_used_bytes{application=\"api-gateway\"")
                .contains("http_server_requests_seconds_bucket{application=\"api-gateway\"");
    }

    @Test
    void scrape_shouldRefuseAMissingOrWrongAccount_inTheCommonFormat() {
        client.get().uri("/actuator/prometheus")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.path").isEqualTo("/actuator/prometheus");
        client.get().uri("/actuator/prometheus")
                .headers(headers -> headers.setBasicAuth(SCRAPER, "wrong-password"))
                .exchange()
                .expectStatus().isUnauthorized();
        client.get().uri("/actuator/prometheus")
                .headers(headers -> headers.setBearerAuth("some-token"))
                .exchange()
                .expectStatus().isUnauthorized();
    }

    // The account means nothing to the gateway elsewhere: the header goes to the service, which refuses it
    @Test
    void basicAuthorizationOnARoute_shouldReachTheServiceUnchecked() {
        client.get().uri("/api/products")
                .headers(headers -> headers.setBasicAuth("anyone", "anything"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.authorization").value(String.class, value -> assertThat(value).startsWith("Basic "));
    }

    private String scrape() {
        return client.get().uri("/actuator/prometheus")
                .headers(headers -> headers.setBasicAuth(SCRAPER, SCRAPER_PASSWORD))
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
    }

    private static void assertCounted(String metrics, String route, int status) {
        assertThat(metrics.lines()).as("%s answered %d", route, status).anyMatch(line ->
                line.startsWith("spring_cloud_gateway_requests_seconds_count{application=\"api-gateway\"")
                        && line.contains("httpStatusCode=\"" + status + "\"")
                        && line.contains("routeId=\"" + route + "\""));
    }
}
