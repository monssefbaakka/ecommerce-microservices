package com.monssef.hrservice.leave;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The rules of a request and of a balance on their own, without Spring or a database
class LeaveRequestTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    @Test
    void setDays_shouldSumTheDaysOfEveryYear() {
        LeaveRequest leave = request(LeaveRequestStatus.PENDING, "2026-12-28", "2027-01-05");

        leave.setDays(new TreeMap<>(Map.of(2026, 4, 2027, 2)));

        assertThat(leave.getDaysCount()).isEqualTo(6);
    }

    @Test
    void overlaps_shouldCountTheFirstAndLastDays() {
        LeaveRequest leave = request(LeaveRequestStatus.APPROVED, "2026-12-14", "2026-12-18");

        assertThat(leave.overlaps(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 21))).isTrue();
        assertThat(leave.overlaps(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 14))).isTrue();
        assertThat(leave.overlaps(LocalDate.of(2026, 12, 19), LocalDate.of(2026, 12, 21))).isFalse();
    }

    @Test
    void approve_shouldRecordWhoAndWhen() {
        LeaveRequest leave = request(LeaveRequestStatus.PENDING, "2026-12-14", "2026-12-18");
        Instant at = Instant.parse("2026-12-08T09:00:00Z");

        leave.approve("manager@example.com", null, at);

        assertThat(leave.getStatus()).isEqualTo(LeaveRequestStatus.APPROVED);
        assertThat(leave.getReviewedBy()).isEqualTo("manager@example.com");
        assertThat(leave.getReviewedAt()).isEqualTo(at);
    }

    @Test
    void reject_shouldThrow409_whenTheRequestIsNoLongerPending() {
        LeaveRequest leave = request(LeaveRequestStatus.CANCELLED, "2026-12-14", "2026-12-18");

        assertThatThrownBy(() -> leave.reject("manager@example.com", "No", Instant.now()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Leave request 1 is already CANCELLED");
    }

    @Test
    void cancel_shouldSayWhetherDaysGoBack() {
        assertThat(request(LeaveRequestStatus.PENDING, "2026-12-01", "2026-12-04").cancel(TODAY)).isFalse();
        assertThat(request(LeaveRequestStatus.APPROVED, "2026-12-09", "2026-12-11").cancel(TODAY)).isTrue();
    }

    @Test
    void cancel_shouldThrow409_onceAnApprovedLeaveHasStarted() {
        LeaveRequest leave = request(LeaveRequestStatus.APPROVED, "2026-12-08", "2026-12-11");

        assertThatThrownBy(() -> leave.cancel(TODAY))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("started on 2026-12-08");
        assertThat(leave.getStatus()).isEqualTo(LeaveRequestStatus.APPROVED);
    }

    @Test
    void cancel_shouldThrow409_onARejectedRequest() {
        assertThatThrownBy(() -> request(LeaveRequestStatus.REJECTED, "2026-12-14", "2026-12-18").cancel(TODAY))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void balance_shouldNeverTakeMoreThanItHasLeft() {
        LeaveBalance balance = LeaveFixtures.balance(employee(4L, "amina@example.com", null), LeaveFixtures.annual(),
                2026, 15);

        balance.take(3);
        assertThat(balance.getRemainingDays()).isZero();
        assertThatThrownBy(() -> balance.take(1))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Insufficient leave balance for 2026: 0 day(s) available, 1 requested");

        balance.giveBack(5);
        assertThat(balance.getUsedDays()).isEqualTo(13);
    }

    private static LeaveRequest request(LeaveRequestStatus status, String start, String end) {
        return LeaveFixtures.request(1L, employee(4L, "amina@example.com", null), LeaveFixtures.annual(), status,
                start, end, Map.of(LocalDate.parse(start).getYear(), 1));
    }
}
