package com.monssef.hrsyncservice.hr;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.monssef.hrsyncservice.support.Contracts;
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

import java.time.LocalDate;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * This side of the contracts with hr-service (contracts/http): the client sends the request of the contract, and
 * understands its answer. hr-service checks in its own tests that it gives that answer to that request.
 */
@SpringBootTest(classes = HrServiceApiTest.FeignClientOnly.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"eureka.client.enabled=false",
                // No database here: the readiness group of application.yml asks for the db health
                "management.endpoint.health.validate-group-membership=false"})
class HrServiceContractTest {

    @RegisterExtension
    static WireMockExtension provider = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void registerProvider(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.hr-service[0].uri", provider::baseUrl);
    }

    @Autowired
    private HrClient client;

    @Autowired
    private CircuitBreakerRegistry breakers;

    @BeforeEach
    void closeTheCircuitBreaker() {
        breakers.circuitBreaker("hr-service").reset();
    }

    static List<Contracts.Http> contracts() {
        return Contracts.calledBy("hr-sync-service");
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

        EmployeeSyncRequest salma = new EmployeeSyncRequest("Salma", "Idrissi", "salma.idrissi@example.com",
                LocalDate.of(2024, 3, 1), "FIN", "Finance", "Comptable", "E001", null);
        switch (contract.name()) {
            case "upsert-employee" -> assertThat(client.upsert("E002", salma))
                    .isEqualTo(new EmployeeSyncResult(12L, "E002", SyncOutcome.CREATED));
            case "upsert-employee-unknown-manager" -> assertRefused(() -> client.upsert("E002", salma),
                    HttpStatus.CONFLICT, "Manager E001 is not known yet");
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
