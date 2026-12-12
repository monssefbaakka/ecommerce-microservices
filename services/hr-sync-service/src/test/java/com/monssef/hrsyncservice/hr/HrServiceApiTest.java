package com.monssef.hrsyncservice.hr;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.monssef.hrsyncservice.auth.ServiceTokenProvider;
import com.monssef.hrsyncservice.client.ServiceUnavailableException;
import com.monssef.hrsyncservice.config.ResilienceConfig;
import com.monssef.hrsyncservice.support.FeignFailures;
import feign.Logger;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignClientProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.LocalDate;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The Feign client over real HTTP, against a fake hr-service (WireMock). "hr-service" is resolved by the
 * LoadBalancer like in production, from a static list instead of Eureka.
 */
@SpringBootTest(classes = HrServiceApiTest.FeignClientOnly.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"eureka.client.enabled=false",
                // No database here: the readiness group of application.yml asks for the db health
                "management.endpoint.health.validate-group-membership=false"})
class HrServiceApiTest {

    /**
     * Just the Feign client of hr-service and what it needs (Jackson, LoadBalancer, discovery, the circuit breaker
     * and retries of application.yml): no database, no web server, no Eureka. Nested in a test class, so the
     * integration tests never scan it.
     */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class,
            UserDetailsServiceAutoConfiguration.class})
    @EnableFeignClients(clients = HrServiceApi.class)
    @Import({HrClient.class, ServiceTokenProvider.class, ResilienceConfig.class})
    static class FeignClientOnly {
    }

    private static final EmployeeSyncRequest SALMA = new EmployeeSyncRequest("Salma", "Idrissi",
            "salma.idrissi@example.com", LocalDate.of(2024, 3, 1), "FIN", "Finance", "Comptable", "E001", null);

    @RegisterExtension
    static WireMockExtension hrService = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void registerHrService(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.hr-service[0].uri", hrService::baseUrl);
    }

    @Autowired
    private FeignClientProperties feignProperties;

    @Autowired
    private HrClient client;

    @Autowired
    private CircuitBreakerRegistry breakers;

    @Autowired
    private RetryRegistry retries;

    @BeforeEach
    void closeTheCircuitBreaker() {
        // Shared by the tests of this class: the failures of one must not open it for the next
        breakers.circuitBreaker("hr-service").reset();
    }

    @Test
    void upsert_shouldPutTheEmployeeByNumber_withAServiceToken() {
        hrService.stubFor(put("/internal/employees/E002")
                .willReturn(okJson("{\"employeeId\":12,\"employeeNumber\":\"E002\",\"outcome\":\"CREATED\"}")));

        EmployeeSyncResult result = client.upsert("E002", SALMA);

        assertThat(result).isEqualTo(new EmployeeSyncResult(12L, "E002", SyncOutcome.CREATED));
        hrService.verify(putRequestedFor(urlEqualTo("/internal/employees/E002"))
                .withHeader("Authorization", matching("Bearer ey.+"))
                .withRequestBody(equalToJson("""
                        {"firstName":"Salma","lastName":"Idrissi","email":"salma.idrissi@example.com",
                         "hireDate":"2024-03-01","departmentCode":"FIN","departmentName":"Finance",
                         "positionTitle":"Comptable","managerNumber":"E001","terminationDate":null}
                        """)));
    }

    @Test
    void upsert_shouldReadASkippedEmployee_withoutAnId() {
        hrService.stubFor(put("/internal/employees/E002")
                .willReturn(okJson("{\"employeeId\":null,\"employeeNumber\":\"E002\",\"outcome\":\"SKIPPED\"}")));

        assertThat(client.upsert("E002", SALMA)).isEqualTo(new EmployeeSyncResult(null, "E002", SyncOutcome.SKIPPED));
    }

    @Test
    void upsert_shouldPassOn409WithTheMessageOfHrService_withoutSendingAgain() {
        hrService.stubFor(put("/internal/employees/E002")
                .willReturn(aResponse().withStatus(409).withHeader("Content-Type", "application/json")
                        .withBody("{\"status\":409,\"error\":\"Conflict\",\"message\":\"Manager E001 is not known yet\"}")));

        assertThatThrownBy(() -> client.upsert("E002", SALMA))
                .isInstanceOf(ResponseStatusException.class)
                .isNotInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Manager E001 is not known yet")
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        hrService.verify(1, putRequestedFor(urlEqualTo("/internal/employees/E002")));
    }

    @Test
    void upsert_shouldSendAgain_whenHrServiceFailsOnce() {
        hrService.stubFor(put("/internal/employees/E002").inScenario("restart")
                .willReturn(serverError()).willSetStateTo("up"));
        hrService.stubFor(put("/internal/employees/E002").inScenario("restart").whenScenarioStateIs("up")
                .willReturn(okJson("{\"employeeId\":12,\"employeeNumber\":\"E002\",\"outcome\":\"UNCHANGED\"}")));

        assertThat(client.upsert("E002", SALMA).outcome()).isEqualTo(SyncOutcome.UNCHANGED);
        hrService.verify(2, putRequestedFor(urlEqualTo("/internal/employees/E002")));
    }

    @Test
    void upsert_shouldThrow503_whenHrServiceKeepsFailing() {
        hrService.stubFor(put("/internal/employees/E002").willReturn(serverError()));

        assertThatThrownBy(() -> client.upsert("E002", SALMA))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("HR service unavailable");
        hrService.verify(3, putRequestedFor(urlEqualTo("/internal/employees/E002")));
    }

    @Test
    void upsert_shouldThrow503_whenHrServiceRejectsTheToken() {
        // A 401 / 403 is a configuration problem between services (different SERVICE_TOKEN_SECRET)
        hrService.stubFor(put("/internal/employees/E002").willReturn(forbidden()));

        assertThatThrownBy(() -> client.upsert("E002", SALMA))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("HR service unavailable");
    }

    @Test
    void upsert_shouldThrow503_whenTheConnectionDrops() {
        hrService.stubFor(put("/internal/employees/E002")
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        assertThatThrownBy(() -> client.upsert("E002", SALMA))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("HR service unavailable");
    }

    @Test
    void timeouts_shouldComeFromApplicationYml_insteadOfTheFeignDefaults() {
        FeignClientProperties.FeignClientConfiguration defaults = feignProperties.getConfig().get("default");

        assertThat(defaults.getConnectTimeout()).isEqualTo(2000);
        assertThat(defaults.getReadTimeout()).isEqualTo(5000);
    }

    @Test
    void loggerLevel_shouldBeBasic_soTheServiceTokenIsNeverLogged() {
        assertThat(feignProperties.getConfig().get("default").getLoggerLevel()).isEqualTo(Logger.Level.BASIC);
    }

    @Test
    void circuitBreakerAndRetry_shouldComeFromApplicationYml() {
        CircuitBreakerConfig breaker = breakers.circuitBreaker("hr-service").getCircuitBreakerConfig();
        RetryConfig retry = retries.retry("hr-service").getRetryConfig();

        assertThat(breaker.getSlidingWindowSize()).isEqualTo(10);
        assertThat(breaker.getMinimumNumberOfCalls()).isEqualTo(5);
        assertThat(breaker.getFailureRateThreshold()).isEqualTo(50f);
        assertThat(breaker.getSlowCallDurationThreshold()).isEqualTo(Duration.ofSeconds(3));
        assertThat(breaker.getRecordExceptionPredicate().test(FeignFailures.readTimeout())).isTrue();
        assertThat(breaker.getRecordExceptionPredicate()
                .test(new ResponseStatusException(HttpStatus.CONFLICT, "Manager E001 is not known yet"))).isFalse();
        assertThat(retry.getMaxAttempts()).isEqualTo(3);
        assertThat(retry.getIntervalBiFunction().apply(1, null)).isEqualTo(200L);
        assertThat(retry.getIntervalBiFunction().apply(2, null)).isEqualTo(400L);
        assertThat(retry.getExceptionPredicate().test(FeignFailures.connectionReset())).isTrue();
        assertThat(retry.getExceptionPredicate().test(FeignFailures.readTimeout())).isFalse();
    }
}
