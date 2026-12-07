package com.monssef.hrservice.contract;

import com.monssef.hrservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Contracts on a real PostgreSQL: dates, overlaps (also when two arrive at once), early end and termination
class ContractIT extends IntegrationTest {

    private long employee;

    @BeforeEach
    void setUpEmployee() throws Exception {
        long position = createPosition(createDepartment("FIN", "Finance"), "Accountant");
        employee = createEmployee("E-1", "amina@example.com", position, null); // hired on 2024-01-01
    }

    @Test
    void contracts_shouldFollowEachOtherWithoutOverlapping() throws Exception {
        long internship = addContract(contract("INTERNSHIP", "2024-01-01", "2024-06-30"));
        long permanent = addContract(contract("PERMANENT", "2024-07-01", null));

        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/contracts", employee),
                        contract("FIXED_TERM", "2025-01-01", "2025-12-31")), hrAdminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "The contract overlaps contract %d (2024-07-01 to open)".formatted(permanent)));

        mockMvc.perform(auth(get("/api/hr/employees/{id}/contracts", employee), hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains((int) permanent, (int) internship))) // most recent first
                .andExpect(jsonPath("$[0].grossMonthlySalary").value(3200.00))
                .andExpect(jsonPath("$[0].weeklyHours").value(35.0))
                .andExpect(jsonPath("$[0].endDate").value(nullValue()));
    }

    @Test
    void create_shouldReturn201WithTheLocationOfTheContract() throws Exception {
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/contracts", employee),
                        contract("PERMANENT", "2024-01-01", null)), hrAdminToken()))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/hr/contracts/1"));
    }

    @Test
    void create_shouldReturn400_onInconsistentDates() throws Exception {
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/contracts", employee),
                        contract("FIXED_TERM", "2024-01-01", null)), hrAdminToken()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/contracts", employee),
                        contract("PERMANENT", "2023-06-01", null)), hrAdminToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The contract starts before the hire date (2024-01-01)"));
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/contracts", employee),
                        Map.of("type", "PERMANENT", "startDate", "2024-01-01", "grossMonthlySalary", "0",
                                "weeklyHours", "60")), hrAdminToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    // The employee's row is locked while a contract is checked and saved: of two overlapping contracts sent at
    // the same moment, exactly one is created
    @Test
    void create_shouldAcceptOnlyOneOfTwoOverlappingContractsSentAtOnce() throws Exception {
        int attempts = 2;
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            calls.add(() -> {
                start.await();
                return mockMvc.perform(auth(json(post("/api/hr/employees/{id}/contracts", employee),
                                contract("PERMANENT", "2024-01-01", null)), hrAdminToken()))
                        .andReturn().getResponse().getStatus();
            });
        }
        ExecutorService executor = Executors.newFixedThreadPool(attempts);
        try {
            List<Future<Integer>> results = calls.stream().map(executor::submit).toList();
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        } finally {
            executor.shutdownNow();
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM contracts", Long.class)).isEqualTo(1);
    }

    @Test
    void end_shouldShortenAContractButNeverExtendIt() throws Exception {
        long fixedTerm = addContract(contract("FIXED_TERM", "2024-01-01", "2024-12-31"));

        mockMvc.perform(auth(json(post("/api/hr/contracts/{id}/end", fixedTerm), Map.of("endDate", "2025-03-31")),
                        hrAdminToken()))
                .andExpect(status().isConflict());
        mockMvc.perform(auth(json(post("/api/hr/contracts/{id}/end", fixedTerm), Map.of("endDate", "2024-09-30")),
                        hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endDate").value("2024-09-30"));

        // The freed months take a new contract
        addContract(contract("PERMANENT", "2024-10-01", null));
    }

    @Test
    void termination_shouldEndTheRunningContract() throws Exception {
        long permanent = addContract(contract("PERMANENT", "2024-01-01", null));

        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/termination", employee),
                        Map.of("terminationDate", "2026-12-31")), hrAdminToken()))
                .andExpect(status().isOk());

        mockMvc.perform(auth(get("/api/hr/contracts/{id}", permanent), hrAdminToken()))
                .andExpect(jsonPath("$.endDate").value("2026-12-31"));
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/contracts", employee),
                        contract("PERMANENT", "2027-01-01", null)), hrAdminToken()))
                .andExpect(status().isConflict());
    }

    @Test
    void anEmployee_shouldOnlyReadTheirOwnContracts() throws Exception {
        long permanent = addContract(contract("PERMANENT", "2024-01-01", null));
        String own = token("amina@example.com", "EMPLOYEE");

        mockMvc.perform(auth(get("/api/hr/employees/me/contracts"), own))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains((int) permanent)));
        mockMvc.perform(auth(get("/api/hr/contracts/{id}", permanent), own))
                .andExpect(status().isForbidden());
        // Salaries are not for managers either
        mockMvc.perform(auth(get("/api/hr/employees/{id}/contracts", employee), token("boss@example.com", "MANAGER")))
                .andExpect(status().isForbidden());
    }

    private long addContract(Map<String, Object> request) throws Exception {
        MvcResult result = mockMvc.perform(auth(json(post("/api/hr/employees/{id}/contracts", employee), request),
                        hrAdminToken()))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }
}
