package com.monssef.gateway;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * The limit of /api/auth/**, made small: 3 requests per client, and one more only after 20 min, so no token
 * comes back while a test runs. Each test uses its own addresses: the buckets live as long as the context.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false",
                "AUTH_RATE_LIMIT_CAPACITY=3",
                "AUTH_RATE_LIMIT_PERIOD=1h"})
@AutoConfigureWebTestClient
class GatewayRateLimitTest {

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
    void login_withinTheLimit_shouldReachAuthServiceAndTellWhatIsLeft() {
        login("203.0.113.1").expectStatus().isOk()
                .expectHeader().valueEquals("X-RateLimit-Remaining", "2")
                .expectBody().jsonPath("$.service").isEqualTo("auth");
        login("203.0.113.1").expectStatus().isOk()
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1");
        login("203.0.113.1").expectStatus().isOk()
                .expectHeader().valueEquals("X-RateLimit-Remaining", "0");
    }

    @Test
    void login_pastTheLimit_shouldReturn429InTheCommonFormatWithoutReachingAuthService() {
        useUp("203.0.113.2");

        login("203.0.113.2")
                .expectStatus().isEqualTo(429)
                .expectHeader().valueEquals("X-RateLimit-Remaining", "0")
                .expectBody()
                .jsonPath("$.status").isEqualTo(429)
                .jsonPath("$.error").isEqualTo("Too Many Requests")
                .jsonPath("$.message").isEqualTo("Trop de tentatives. Réessaie dans une minute.")
                .jsonPath("$.path").isEqualTo("/api/auth/login")
                .jsonPath("$.errors").isEmpty()
                .jsonPath("$.service").doesNotExist(); // the stub's echo: auth-service never got it
    }

    @Test
    void register_shouldTakeFromTheSameBucketAsLogin() {
        useUp("203.0.113.3");

        client.post().uri("/api/auth/register")
                .header("X-Forwarded-For", "203.0.113.3")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isEqualTo(429);
    }

    @Test
    void oneClientPastTheLimit_shouldNotBlockAnother() {
        useUp("203.0.113.4");

        login("203.0.113.5").expectStatus().isOk();
    }

    @Test
    void forgedFirstEntries_shouldNotGiveANewBucket() {
        // The proxy appends the address it sees: what the client wrote before it does not change the key
        useUp("198.51.100.1, 203.0.113.6");

        login("198.51.100.2, 203.0.113.6").expectStatus().isEqualTo(429);
    }

    @Test
    void withoutForwardedHeader_shouldLimitTheAddressOfTheConnection() {
        for (int i = 0; i < 3; i++) {
            loginWithoutForwardedHeader().expectStatus().isOk();
        }

        loginWithoutForwardedHeader().expectStatus().isEqualTo(429);
    }

    @Test
    void otherRoutes_shouldNotBeLimited() {
        useUp("203.0.113.7");

        for (int i = 0; i < 5; i++) {
            client.get().uri("/api/products")
                    .header("X-Forwarded-For", "203.0.113.7")
                    .exchange()
                    .expectStatus().isOk()
                    .expectHeader().doesNotExist("X-RateLimit-Remaining");
        }
    }

    private void useUp(String forwardedFor) {
        for (int i = 0; i < 3; i++) {
            login(forwardedFor).expectStatus().isOk();
        }
    }

    private WebTestClient.ResponseSpec login(String forwardedFor) {
        return client.post().uri("/api/auth/login")
                .header("X-Forwarded-For", forwardedFor)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange();
    }

    private WebTestClient.ResponseSpec loginWithoutForwardedHeader() {
        return client.post().uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange();
    }
}
