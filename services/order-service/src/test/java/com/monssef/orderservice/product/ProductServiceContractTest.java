package com.monssef.orderservice.product;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.monssef.orderservice.support.Contracts;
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
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * This side of the contracts with product-service (contracts/http): the client sends the request of the contract, and
 * understands its answer. product-service checks in its own tests that it gives that answer to that request.
 */
@SpringBootTest(classes = ProductServiceApiTest.FeignClientOnly.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"eureka.client.enabled=false",
                // No database here: the readiness group of application.yml asks for the db health
                "management.endpoint.health.validate-group-membership=false"})
class ProductServiceContractTest {

    @RegisterExtension
    static WireMockExtension provider = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void registerProvider(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.product-service[0].uri", provider::baseUrl);
    }

    @Autowired
    private ProductClient client;

    @Autowired
    private CircuitBreakerRegistry breakers;

    @BeforeEach
    void closeTheCircuitBreaker() {
        breakers.circuitBreaker("product-service").reset();
    }

    static List<Contracts.Http> contracts() {
        return Contracts.calledBy("order-service");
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

        UUID reservation = UUID.fromString("7b0f3f3e-6b7c-4a55-9b5e-0f6f4c0f1a11");
        List<StockLine> lines = List.of(new StockLine(1L, 2));
        switch (contract.name()) {
            case "find-products" -> assertThat(client.findAll(List.of(1L, 2L)).values()).containsExactlyInAnyOrder(
                    new ProductInfo(1L, "iPhone 15", new BigDecimal("999.99"), 10),
                    new ProductInfo(2L, "Case", new BigDecimal("19.9"), 0));
            case "reserve-stock" -> assertThat(client.reserve(reservation, lines))
                    .containsExactly(new ReservedItem(1L, "iPhone 15", new BigDecimal("999.99"), 2));
            case "reserve-stock-insufficient" -> assertRefused(() -> client.reserve(reservation, lines),
                    HttpStatus.CONFLICT, "Not enough stock for product 1 (iPhone 15): 1 left");
            case "release-stock" -> client.release(reservation);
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
