package com.monssef.hrservice.leave;

import com.monssef.hrservice.messaging.MessagingConfig;
import com.monssef.hrservice.messaging.OutboxPublisher;
import com.monssef.hrservice.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Leave requests on a real PostgreSQL and RabbitMQ, with the calendar of application.yml. The future leaves are
 * in 2029-2030 (only the yearly holidays there), so that they stay in the future; the past ones in 2025.
 */
class LeaveRequestIT extends IntegrationTest {

    private static final long ANNUAL = 1;  // 18 days a year (V6)
    private static final long SICK = 2;    // no allowance

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    private final Queue queue = new Queue("test.leave-approved");

    private long amina;

    @BeforeEach
    void setUpTeam() throws Exception {
        long position = createPosition(createDepartment("FIN", "Finance"), "Accountant");
        long manager = createEmployee("E-1", "manager@example.com", position, null);
        amina = createEmployee("E-2", "amina@example.com", position, manager);
        createEmployee("E-3", "other@example.com", position, null);
    }

    @AfterEach
    void deleteTheQueue() {
        amqpAdmin.deleteQueue(queue.getName());
    }

    @Test
    void request_approve_cancel_shouldMoveTheBalance() throws Exception {
        // Monday 4 to Friday 8 February 2030
        long id = ask(amina(), ANNUAL, "2030-02-04", "2030-02-08");
        balance(amina(), 2030).andExpect(jsonPath("$[0].pendingDays").value(5))
                .andExpect(jsonPath("$[0].availableDays").value(13));

        mockMvc.perform(auth(get("/api/hr/leave-requests").param("status", "PENDING"), manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) id)));
        mockMvc.perform(auth(json(post("/api/hr/leave-requests/{id}/approve", id), Map.of("comment", "OK")), manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedBy").value("manager@example.com"));
        balance(amina(), 2030).andExpect(jsonPath("$[0].usedDays").value(5))
                .andExpect(jsonPath("$[0].pendingDays").value(0))
                .andExpect(jsonPath("$[0].availableDays").value(13));
        assertThat(outboxTypes()).containsExactly(LeaveEvents.APPROVED);

        mockMvc.perform(auth(post("/api/hr/leave-requests/{id}/cancel", id), amina()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        balance(amina(), 2030).andExpect(jsonPath("$[0].usedDays").value(0))
                .andExpect(jsonPath("$[0].availableDays").value(18));
    }

    @Test
    void approval_shouldPublishLeaveApproved() throws Exception {
        amqpAdmin.declareQueue(queue);
        amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EXCHANGE))
                .with(LeaveEvents.APPROVED));
        long id = ask(amina(), ANNUAL, "2030-02-04", "2030-02-08");
        mockMvc.perform(auth(post("/api/hr/leave-requests/{id}/approve", id), hrAdminToken()))
                .andExpect(status().isOk());

        publisher.publishPending();

        Message message = rabbitTemplate.receive(queue.getName(), 10_000);
        assertThat(message).isNotNull();
        JsonNode event = objectMapper.readTree(message.getBody());
        assertThat(event.get("leaveRequestId").asLong()).isEqualTo(id);
        assertThat(event.get("employeeEmail").asString()).isEqualTo("amina@example.com");
        assertThat(event.get("leaveTypeCode").asString()).isEqualTo("ANNUAL");
        assertThat(event.get("startDate").asString()).isEqualTo("2030-02-04");
        assertThat(event.get("endDate").asString()).isEqualTo("2030-02-08");
        assertThat(event.get("daysCount").asInt()).isEqualTo(5);
        assertThat(event.get("reviewedBy").asString()).isEqualTo("hr@example.com");
    }

    @Test
    void request_shouldBeRefused_beyondTheBalance_unlessTheTypeHasNone() throws Exception {
        // 4 March to 5 April 2030: 5 weeks, 25 working days
        mockMvc.perform(auth(json(post("/api/hr/leave-requests"), leave(ANNUAL, "2030-03-04", "2030-04-05")), amina()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Insufficient leave balance for 2030: 18 day(s) available, 25 requested"));

        ask(amina(), SICK, "2030-03-04", "2030-04-05");
    }

    @Test
    void request_shouldCountThePendingOnesAgainstTheBalance() throws Exception {
        ask(amina(), ANNUAL, "2030-03-04", "2030-03-15"); // 10 days

        mockMvc.perform(auth(json(post("/api/hr/leave-requests"), leave(ANNUAL, "2030-04-01", "2030-04-12")), amina()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Insufficient leave balance for 2030: 8 day(s) available, 10 requested"));
    }

    @Test
    void request_shouldNotOverlapAnother_untilItIsRejected() throws Exception {
        long first = ask(amina(), ANNUAL, "2030-02-04", "2030-02-08");

        mockMvc.perform(auth(json(post("/api/hr/leave-requests"), leave(SICK, "2030-02-08", "2030-02-12")), amina()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "The leave overlaps your PENDING request %d (2030-02-04 to 2030-02-08)".formatted(first)));

        mockMvc.perform(auth(json(post("/api/hr/leave-requests/{id}/reject", first), Map.of("comment", "Clôture")),
                        manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewComment").value("Clôture"));
        ask(amina(), SICK, "2030-02-08", "2030-02-12");
    }

    @Test
    void request_shouldSkipWeekEndsAndHolidays() throws Exception {
        mockMvc.perform(auth(json(post("/api/hr/leave-requests"), leave(ANNUAL, "2030-02-09", "2030-02-10")), amina()))
                .andExpect(status().isBadRequest());

        // Monday 31 December 2029 to Friday 4 January 2030, the 1st being a holiday
        MvcResult result = mockMvc.perform(auth(json(post("/api/hr/leave-requests"),
                        leave(ANNUAL, "2029-12-31", "2030-01-04")), amina()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.daysCount").value(4))
                .andExpect(jsonPath("$.daysByYear.2029").value(1))
                .andExpect(jsonPath("$.daysByYear.2030").value(3))
                .andReturn();
        mockMvc.perform(auth(post("/api/hr/leave-requests/{id}/approve", body(result).get("id").asLong()), manager()))
                .andExpect(status().isOk());

        balance(amina(), 2029).andExpect(jsonPath("$[0].usedDays").value(1));
        balance(amina(), 2030).andExpect(jsonPath("$[0].usedDays").value(3));
    }

    @Test
    void cancel_shouldBeRefused_onceAnApprovedLeaveHasStarted() throws Exception {
        long past = ask(amina(), ANNUAL, "2025-06-02", "2025-06-06");
        mockMvc.perform(auth(post("/api/hr/leave-requests/{id}/approve", past), manager()))
                .andExpect(status().isOk());

        mockMvc.perform(auth(post("/api/hr/leave-requests/{id}/cancel", past), amina()))
                .andExpect(status().isConflict());
    }

    @Test
    void onlyTheEmployeeTheirManagerAndHr_shouldSeeOrDecide() throws Exception {
        long id = ask(amina(), ANNUAL, "2030-02-04", "2030-02-08");
        String other = token("other@example.com", "MANAGER");

        mockMvc.perform(auth(get("/api/hr/leave-requests/{id}", id), other)).andExpect(status().isNotFound());
        mockMvc.perform(auth(post("/api/hr/leave-requests/{id}/approve", id), other)).andExpect(status().isNotFound());
        mockMvc.perform(auth(post("/api/hr/leave-requests/{id}/approve", id), token("amina@example.com", "HR_ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(auth(post("/api/hr/leave-requests/{id}/cancel", id), manager()))
                .andExpect(status().isForbidden());
        mockMvc.perform(auth(get("/api/hr/leave-requests"), other))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(auth(get("/api/hr/employees/{id}/leave-balances", amina), other))
                .andExpect(status().isNotFound());
        mockMvc.perform(auth(get("/api/hr/employees/{id}/leave-balances", amina), manager()))
                .andExpect(status().isOk());

        mockMvc.perform(auth(get("/api/hr/employees/me/leave-requests"), amina()))
                .andExpect(jsonPath("$.content[0].id").value(id));
        mockMvc.perform(auth(get("/api/hr/leave-requests").param("employeeId", String.valueOf(amina)), hrAdminToken()))
                .andExpect(jsonPath("$.page.totalElements").value(1));

        // HR_ADMIN also sees the requests of an employee without a manager
        ask(other, ANNUAL, "2030-02-04", "2030-02-08");
        mockMvc.perform(auth(get("/api/hr/leave-requests"), hrAdminToken()))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    // The employee's row is locked while a request is checked and saved: of two requests sent at the same moment
    // that would each fit in the balance but not together, exactly one is created
    @Test
    void create_shouldAcceptOnlyOneOfTwoRequestsTheBalanceCannotHoldBoth() throws Exception {
        List<Map<String, Object>> requests = List.of(
                leave(ANNUAL, "2030-03-04", "2030-03-15"), leave(ANNUAL, "2030-04-01", "2030-04-12")); // 10 days each
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Integer>> calls = new ArrayList<>();
        for (Map<String, Object> request : requests) {
            calls.add(() -> {
                start.await();
                return mockMvc.perform(auth(json(post("/api/hr/leave-requests"), request), amina()))
                        .andReturn().getResponse().getStatus();
            });
        }
        ExecutorService executor = Executors.newFixedThreadPool(requests.size());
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
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM leave_requests", Long.class)).isEqualTo(1);
    }

    private long ask(String token, long leaveTypeId, String start, String end) throws Exception {
        MvcResult result = mockMvc.perform(auth(json(post("/api/hr/leave-requests"), leave(leaveTypeId, start, end)),
                        token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        return body(result).get("id").asLong();
    }

    private ResultActions balance(String token, int year) throws Exception {
        return mockMvc.perform(auth(get("/api/hr/employees/me/leave-balances").param("year", String.valueOf(year)),
                        token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].leaveTypeCode").value("ANNUAL"));
    }

    private static Map<String, Object> leave(long leaveTypeId, String start, String end) {
        return new HashMap<>(Map.of("leaveTypeId", leaveTypeId, "startDate", start, "endDate", end));
    }

    // The events of the leave requests only: creating the employees wrote theirs
    private List<String> outboxTypes() {
        return jdbcTemplate.queryForList("SELECT type FROM outbox_events WHERE type LIKE 'leave.%' ORDER BY seq",
                String.class);
    }

    private String amina() {
        return token("amina@example.com", "EMPLOYEE");
    }

    private String manager() {
        return token("manager@example.com", "MANAGER");
    }
}
