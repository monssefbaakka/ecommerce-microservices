package com.monssef.paymentservice.order;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.monssef.paymentservice.support.Contracts;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * This side of the contracts with order-service (contracts/http): the client sends the request of the contract, and
 * understands its answer. order-service checks in its own tests that it gives that answer to that request.
 */
@SpringBootTest(classes = OrderServiceApiTest.FeignClientOnly.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"eureka.client.enabled=false",
                // No database here: the readiness group of application.yml asks for the db health
                "management.endpoint.health.validate-group-membership=false"})
class OrderServiceContractTest {

    @RegisterExtension
    static WireMockExtension provider = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void registerProvider(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.order-service[0].uri", provider::baseUrl);
    }

    @Autowired
    private OrderClient client;

    @Autowired
    private CircuitBreakerRegistry breakers;

    @BeforeEach
    void closeTheCircuitBreaker() {
        breakers.circuitBreaker("order-service").reset();
    }

    static List<Contracts.Http> contracts() {
        return Contracts.calledBy("payment-service");
    }

    @ParameterizedTest
    @MethodSource("contracts")
    void client_shouldSendTheRequest_andUnderstandTheAnswer(Contracts.Http contract) {
        // Any other request gets the 404 of WireMock, without the message the assertions look for
        MappingBuilder request = request(contract.method(), urlEqualTo(contract.url()))
                .withHeader("Authorization", matching("Bearer ey.+"));
        if (contract.requestBody() != null) {
            request.withRequestBody(equalToJson(contract.requestBody()));
        }
        provider.stubFor(request.willReturn(contract.responseBody() == null
                ? status(contract.status())
                : jsonResponse(contract.responseBody(), contract.status())));

        switch (contract.name()) {
            case "find-order" -> assertThat(client.find(7L)).isEqualTo(
                    new OrderSummary(7L, "john@example.com", OrderStatus.PENDING, new BigDecimal("1999.98")));
            case "find-order-unknown" -> assertRefused(() -> client.find(99L),
                    HttpStatus.NOT_FOUND, "Order with id 99 not found");
            default -> throw new AssertionError("No test for the contract " + contract);
        }
        assertThat(provider.findAllUnmatchedRequests()).isEmpty();
    }

    private static void assertRefused(Runnable call, HttpStatus status, String message) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class, refusal -> {
            assertThat(refusal.getStatusCode()).isEqualTo(status);
            assertThat(refusal.getReason()).isEqualTo(message);
        });
    }
}
