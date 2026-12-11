package com.monssef.hrsyncservice.sync;

import com.monssef.hrsyncservice.support.FakeSap;
import com.monssef.hrsyncservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An import end to end: POST /api/sync/import, the pages of SAP read with its token, each employee sent to hr-service
 * with a SERVICE token, the log written, the reference data kept in Redis.
 */
class ImportIT extends IntegrationTest {

    @BeforeEach
    void referenceData() {
        FakeSap.department(SAP, "FIN", "Finance");
        FakeSap.jobCode(SAP, "ACC", "Comptable");
    }

    @Test
    void anImport_shouldSendEveryEmployeeManagersFirst_andLogWhatFailed() throws Exception {
        FakeSap.employments(SAP,
                FakeSap.employment("E002", "e002@example.com", "E001"),
                FakeSap.employment("E003", null, "E001"),             // no email in SAP
                FakeSap.employment("E001", "e001@example.com", "NO_MANAGER"));
        HR_SERVICE.stubFor(put("/internal/employees/E001")
                .willReturn(okJson("{\"employeeId\":1,\"employeeNumber\":\"E001\",\"outcome\":\"UNCHANGED\"}")));
        HR_SERVICE.stubFor(put("/internal/employees/E002")
                .willReturn(okJson("{\"employeeId\":2,\"employeeNumber\":\"E002\",\"outcome\":\"CREATED\"}")));

        JsonNode log = importAndWait();

        assertThat(log.get("status").asString()).isEqualTo("PARTIAL");
        assertThat(log.get("trigger").asString()).isEqualTo("MANUAL");
        assertThat(log.get("triggeredBy").asString()).isEqualTo("hr@example.com");
        assertThat(log.get("read").asInt()).isEqualTo(3);
        assertThat(log.get("created").asInt()).isEqualTo(1);
        assertThat(log.get("unchanged").asInt()).isEqualTo(1);
        assertThat(log.get("failed").asInt()).isEqualTo(1);
        assertThat(log.get("errors").get(0).get("employeeNumber").asString()).isEqualTo("E003");
        assertThat(log.get("errors").get(0).get("message").asString())
                .isEqualTo("Employee E003 has no email (User.email) in SAP");

        List<String> sent = HR_SERVICE.getAllServeEvents().reversed().stream()
                .map(event -> event.getRequest().getUrl()).toList();
        assertThat(sent).containsExactly("/internal/employees/E001", "/internal/employees/E002");
        HR_SERVICE.verify(putRequestedFor(urlEqualTo("/internal/employees/E002"))
                .withHeader("Authorization", matching("Bearer ey.+"))
                .withRequestBody(equalToJson("""
                        {"firstName":"First E002","lastName":"Last E002","email":"e002@example.com",
                         "hireDate":"2024-03-01","departmentCode":"FIN","departmentName":"Finance",
                         "positionTitle":"Comptable","managerNumber":"E001","terminationDate":null}
                        """)));
        SAP.verify(getRequestedFor(urlPathEqualTo("/odata/v2/EmpEmployment"))
                .withHeader("Authorization", equalTo("Bearer it-token")));
    }

    @Test
    void theNamesOfSap_shouldBeKeptInRedis_andAskedForOnce() throws Exception {
        FakeSap.employments(SAP, FakeSap.employment("E001", "e001@example.com", "NO_MANAGER"),
                FakeSap.employment("E002", "e002@example.com", "E001"));
        HR_SERVICE.stubFor(put(urlPathMatching("/internal/employees/.*"))
                .willReturn(okJson("{\"employeeId\":1,\"employeeNumber\":\"E001\",\"outcome\":\"UNCHANGED\"}")));

        importAndWait();
        importAndWait();

        // Two imports of two employees in FIN: one call to SAP for the name
        SAP.verify(1, getRequestedFor(urlPathEqualTo("/odata/v2/FODepartment")));
        SAP.verify(1, getRequestedFor(urlPathEqualTo("/odata/v2/FOJobCode")));
        assertThat(redis.opsForValue().get("hr-sync::sap-departments::FIN")).isEqualTo("Finance");
        assertThat(redis.getExpire("hr-sync::sap-departments::FIN")).isBetween(3500L, 3600L);
    }

    @Test
    void anImport_shouldFail_whenSapIsDown_withoutCallingHrService() throws Exception {
        SAP.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlPathEqualTo("/odata/v2/EmpEmployment"))
                .willReturn(serviceUnavailable()));

        JsonNode log = importAndWait();

        assertThat(log.get("status").asString()).isEqualTo("FAILED");
        assertThat(log.get("message").asString())
                .isEqualTo("SAP SuccessFactors unavailable: GET EmpEmployment answered 503");
        assertThat(HR_SERVICE.getAllServeEvents()).isEmpty();
    }

    @Test
    void anImport_shouldStop_whenHrServiceIsDown() throws Exception {
        FakeSap.employments(SAP, FakeSap.employment("E001", "e001@example.com", "NO_MANAGER"),
                FakeSap.employment("E002", "e002@example.com", "NO_MANAGER"));
        HR_SERVICE.stubFor(put(urlPathMatching("/internal/employees/.*")).willReturn(serverError()));

        JsonNode log = importAndWait();

        assertThat(log.get("status").asString()).isEqualTo("FAILED");
        assertThat(log.get("message").asString()).isEqualTo("HR service unavailable");
        // E001 tried three times, E002 never
        HR_SERVICE.verify(3, putRequestedFor(urlEqualTo("/internal/employees/E001")));
        HR_SERVICE.verify(0, putRequestedFor(urlEqualTo("/internal/employees/E002")));
    }

    @Test
    void aSecondImport_shouldBeRefused_whileOneIsRunning() throws Exception {
        jdbcTemplate.update("INSERT INTO sync_log (direction, trigger_type, status, started_at) "
                + "VALUES ('SAP_TO_HR', 'SCHEDULED', 'RUNNING', now())");

        mockMvc.perform(auth(post("/api/sync/import"), hrAdminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("An import is already running"));
    }

    @Test
    void anImportLeftRunningByAStoppedInstance_shouldBeMarkedFailed_andNotBlockTheNext() throws Exception {
        jdbcTemplate.update("INSERT INTO sync_log (direction, trigger_type, status, started_at) "
                + "VALUES ('SAP_TO_HR', 'SCHEDULED', 'RUNNING', ?)", java.sql.Timestamp.from(Instant.now().minus(Duration.ofHours(3))));
        FakeSap.employments(SAP);

        assertThat(importAndWait().get("status").asString()).isEqualTo("SUCCESS");

        assertThat(jdbcTemplate.queryForObject("SELECT message FROM sync_log WHERE id = 1", String.class))
                .isEqualTo("Abandoned: the instance running it stopped before the end");
    }

    @Test
    void theLog_shouldList_theMostRecentFirst() throws Exception {
        FakeSap.employments(SAP);
        long first = importAndWait().get("id").asLong();
        long second = importAndWait().get("id").asLong();

        mockMvc.perform(auth(get("/api/sync/logs"), hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(second))
                .andExpect(jsonPath("$.content[1].id").value(first))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    // Starts an import as HR_ADMIN and waits for its end: it runs in the background
    private JsonNode importAndWait() throws Exception {
        MvcResult started = mockMvc.perform(auth(post("/api/sync/import"), hrAdminToken()))
                .andExpect(status().isAccepted())
                .andReturn();
        long id = body(started).get("id").asLong();
        return await().atMost(Duration.ofSeconds(20)).pollInterval(Duration.ofMillis(200)).until(() -> {
            MvcResult result = mockMvc.perform(auth(get("/api/sync/logs/" + id), hrAdminToken())).andReturn();
            return body(result);
        }, log -> !"RUNNING".equals(log.get("status").asString()));
    }
}
