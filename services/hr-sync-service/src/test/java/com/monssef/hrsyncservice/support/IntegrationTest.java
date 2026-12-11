package com.monssef.hrsyncservice.support;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

/**
 * Base class of the integration tests: the whole service (security, JPA, Flyway schema, RabbitMQ listener, Redis
 * cache) on real containers, called through MockMvc. SAP SuccessFactors and hr-service are two WireMock servers,
 * started once for every test class (they share the Spring context, so the same addresses). No Eureka server:
 * "hr-service" is resolved from a static list. Skipped, not failed, without Docker.
 */
@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Import(ContainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class IntegrationTest {

    protected static final WireMockServer SAP = new WireMockServer(wireMockConfig().dynamicPort());
    protected static final WireMockServer HR_SERVICE = new WireMockServer(wireMockConfig().dynamicPort());

    static {
        SAP.start();
        HR_SERVICE.start();
    }

    @DynamicPropertySource
    static void fakeServers(DynamicPropertyRegistry registry) {
        registry.add("sap.base-url", SAP::baseUrl);
        registry.add("spring.cloud.discovery.client.simple.instances.hr-service[0].uri", HR_SERVICE::baseUrl);
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected StringRedisTemplate redis;

    @Autowired
    protected TestClock clock;

    @Autowired
    private CircuitBreakerRegistry breakers;

    // Each test starts from an empty log and cache, closed circuit breakers, fake servers without stubs, the real time
    @BeforeEach
    void cleanUp() {
        clock.reset();
        jdbcTemplate.execute("TRUNCATE sync_log, sync_log_errors, processed_events RESTART IDENTITY CASCADE");
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();
        breakers.getAllCircuitBreakers().forEach(breaker -> breaker.reset());
        SAP.resetAll();
        HR_SERVICE.resetAll();
        FakeSap.logIn(SAP);
    }

    protected String hrAdminToken() {
        return token("hr@example.com", "HR_ADMIN");
    }

    protected String token(String email, String role) {
        return "Bearer " + TestTokens.create(email, role, Duration.ofHours(1));
    }

    protected MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, token);
    }

    protected JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
