package com.monssef.hrservice.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base class of the integration tests: the whole service (security, JPA, Flyway schema)
 * on a real PostgreSQL, called through MockMvc. No Eureka server in the tests: registration is off.
 * Tokens are signed with the service's own key, like auth-service would. Skipped, not failed, without Docker.
 */
@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected TestClock clock;

    // Each test starts from empty tables, but for the leave types V6 inserts, and on the real time: tests never
    // depend on the order they run in
    @BeforeEach
    void cleanDatabase() {
        clock.reset();
        jdbcTemplate.execute(
                "TRUNCATE onboarding_tasks, payslips, attendances, leave_request_days, leave_requests, leave_balances, contracts, employees, positions, "
                        + "departments, outbox_events RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM leave_types WHERE code NOT IN ('ANNUAL', 'SICK', 'MATERNITY', 'UNPAID')");
    }

    // Platform administrator: the only role allowed on /actuator/metrics
    protected String adminToken() {
        return token("admin@example.com", "ADMIN");
    }

    protected String hrAdminToken() {
        return token("hr@example.com", "HR_ADMIN");
    }

    protected String employeeToken() {
        return token("employee@example.com", "EMPLOYEE");
    }

    protected String userToken() {
        return token("john@example.com", "USER");
    }

    protected String token(String email, String role) {
        return "Bearer " + TestTokens.create(email, role, Duration.ofHours(1));
    }

    protected MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, Object body)
            throws Exception {
        return request.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    protected MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, token);
    }

    protected JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    // --- HR data created through the API, as HR_ADMIN ---

    protected long createDepartment(String code, String name) throws Exception {
        return create("/api/hr/departments", Map.of("code", code, "name", name));
    }

    protected long createPosition(long departmentId, String title) throws Exception {
        return create("/api/hr/positions", Map.of("title", title, "departmentId", departmentId));
    }

    protected long createEmployee(String employeeNumber, String email, long positionId, Long managerId)
            throws Exception {
        Map<String, Object> request = new HashMap<>(Map.of(
                "employeeNumber", employeeNumber,
                "firstName", "First " + employeeNumber,
                "lastName", "Last " + employeeNumber,
                "email", email,
                "hireDate", "2024-01-01",
                "positionId", positionId));
        if (managerId != null) {
            request.put("managerId", managerId);
        }
        return create("/api/hr/employees", request);
    }

    protected Map<String, Object> contract(String type, String startDate, String endDate) {
        Map<String, Object> request = new HashMap<>(Map.of(
                "type", type, "startDate", startDate, "grossMonthlySalary", "3200.00", "weeklyHours", "35"));
        if (endDate != null) {
            request.put("endDate", endDate);
        }
        return request;
    }

    private long create(String url, Map<String, Object> request) throws Exception {
        MvcResult result = mockMvc.perform(auth(json(post(url), request), hrAdminToken()))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }
}
