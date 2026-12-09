package com.monssef.hrservice.attendance;

import com.monssef.hrservice.attendance.dto.AttendanceDayDTO;
import com.monssef.hrservice.calendar.WorkingDayCalendar;
import com.monssef.hrservice.config.SchedulingConfig;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.leave.LeaveFixtures;
import com.monssef.hrservice.leave.LeaveRequestRepository;
import com.monssef.hrservice.leave.LeaveRequestStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceTest {

    // 09:00, 10 minutes of tolerance, 8 hours a day, 1 hour of break past 6 hours
    private static final AttendanceRules RULES = new AttendanceRules(LocalTime.of(9, 0), Duration.ofMinutes(10),
            Duration.ofHours(8), Duration.ofHours(1), Duration.ofHours(6));

    // Week-end on Saturday and Sunday, 1 January off every year
    private static final WorkingDayCalendar CALENDAR = new WorkingDayCalendar(
            Set.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), Set.of(MonthDay.of(1, 1)), Set.of());

    @Mock
    private AttendanceRepository repository;

    @Mock
    private EmployeeService employeeService;

    @Mock
    private LeaveRequestRepository leaveRequestRepository;

    // Hired on 2024-01-01 (EmployeeFixtures)
    private final Employee manager = employee(1L, "manager@example.com", null);
    private final Employee amina = employee(4L, "amina@example.com", manager);

    // --- check-in ---

    @Test
    void checkIn_shouldBePresent_withinTheTolerance() {
        givenAmina();
        when(repository.save(any(Attendance.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Tuesday 8 December 2026
        AttendanceDayDTO result = at("2026-12-08T09:10:30").checkIn("amina@example.com");

        assertThat(result.getDate()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(result.getStatus()).isEqualTo(AttendanceStatus.PRESENT);
        assertThat(result.getLateMinutes()).isZero();
        assertThat(result.getCheckIn()).isEqualTo(local("2026-12-08T09:10:30"));
        assertThat(result.getWorkedMinutes()).isNull();
    }

    @Test
    void checkIn_shouldBeLate_pastTheTolerance() {
        givenAmina();
        when(repository.save(any(Attendance.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AttendanceDayDTO result = at("2026-12-08T09:25:00").checkIn("amina@example.com");

        assertThat(result.getStatus()).isEqualTo(AttendanceStatus.LATE);
        assertThat(result.getLateMinutes()).isEqualTo(25);
    }

    @Test
    void checkIn_shouldNeverBeLate_onADayOff() {
        givenAmina();
        when(repository.save(any(Attendance.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Saturday 12 December
        AttendanceDayDTO result = at("2026-12-12T11:00:00").checkIn("amina@example.com");

        assertThat(result.getStatus()).isEqualTo(AttendanceStatus.PRESENT);
        assertThat(result.getLateMinutes()).isZero();
    }

    @Test
    void checkIn_shouldThrow409_onTheSecondOfTheDay() {
        givenAmina();
        when(repository.findByEmployeeIdAndWorkDate(4L, LocalDate.of(2026, 12, 8)))
                .thenReturn(Optional.of(attendance("2026-12-08T08:55:00", null)));

        assertStatus(() -> at("2026-12-08T14:00:00").checkIn("amina@example.com"),
                HttpStatus.CONFLICT, "You already checked in today at 08:55");
        verify(repository, never()).save(any());
    }

    @Test
    void checkIn_shouldThrow409_onADayOfAnApprovedLeave() {
        givenAmina();
        when(leaveRequestRepository.findOverlapping(eq(4L), eq(Set.of(LeaveRequestStatus.APPROVED)),
                eq(LocalDate.of(2026, 12, 8)), eq(LocalDate.of(2026, 12, 8))))
                .thenReturn(List.of(LeaveFixtures.request(9L, amina, LeaveFixtures.annual(),
                        LeaveRequestStatus.APPROVED, "2026-12-07", "2026-12-11", Map.of(2026, 5))));

        assertStatus(() -> at("2026-12-08T09:00:00").checkIn("amina@example.com"),
                HttpStatus.CONFLICT, "You are on leave today");
        verify(repository, never()).save(any());
    }

    @Test
    void checkIn_shouldThrow409_beforeTheHireDate() {
        amina.setHireDate(LocalDate.of(2027, 1, 4));
        givenAmina();

        assertStatus(() -> at("2026-12-08T09:00:00").checkIn("amina@example.com"),
                HttpStatus.CONFLICT, "You only join the company on 2027-01-04");
    }

    @Test
    void checkIn_shouldThrow409_onceTheEmployeeHasLeft() {
        amina.terminate(LocalDate.of(2026, 11, 30));
        givenAmina();

        assertStatus(() -> at("2026-12-08T09:00:00").checkIn("amina@example.com"),
                HttpStatus.CONFLICT, "You have left the company");
        verify(repository, never()).findByEmployeeIdAndWorkDate(any(), any());
    }

    // --- check-out ---

    @Test
    void checkOut_shouldCountTheTimeWorkedAndTheOvertime() {
        givenAmina();
        Attendance today = attendance("2026-12-08T08:30:00", null);
        when(repository.findByEmployeeIdAndWorkDate(4L, LocalDate.of(2026, 12, 8))).thenReturn(Optional.of(today));

        AttendanceDayDTO result = at("2026-12-08T18:00:00").checkOut("amina@example.com");

        // 9 h 30 less the hour of break: 8 h 30, 30 minutes over the day
        assertThat(result.getWorkedMinutes()).isEqualTo(510);
        assertThat(result.getOvertimeMinutes()).isEqualTo(30);
        assertThat(result.getCheckOut()).isEqualTo(local("2026-12-08T18:00:00"));
        assertThat(today.isCheckedOut()).isTrue();
    }

    @Test
    void checkOut_shouldCountEveryMinuteAsOvertime_onADayOff() {
        givenAmina();
        when(repository.findByEmployeeIdAndWorkDate(4L, LocalDate.of(2026, 12, 12)))
                .thenReturn(Optional.of(attendance("2026-12-12T10:00:00", null)));

        AttendanceDayDTO result = at("2026-12-12T13:00:00").checkOut("amina@example.com");

        assertThat(result.getWorkedMinutes()).isEqualTo(180);
        assertThat(result.getOvertimeMinutes()).isEqualTo(180);
    }

    @Test
    void checkOut_shouldThrow409_withoutACheckInToday() {
        givenAmina();
        when(repository.findByEmployeeIdAndWorkDate(4L, LocalDate.of(2026, 12, 8))).thenReturn(Optional.empty());

        assertStatus(() -> at("2026-12-08T18:00:00").checkOut("amina@example.com"),
                HttpStatus.CONFLICT, "You have not checked in today");
    }

    @Test
    void checkOut_shouldThrow409_onTheSecondOfTheDay() {
        givenAmina();
        when(repository.findByEmployeeIdAndWorkDate(4L, LocalDate.of(2026, 12, 8)))
                .thenReturn(Optional.of(attendance("2026-12-08T08:30:00", "2026-12-08T17:30:00")));

        assertStatus(() -> at("2026-12-08T18:00:00").checkOut("amina@example.com"),
                HttpStatus.CONFLICT, "You already checked out today at 17:30");
    }

    // --- helpers ---

    // This local time of Casablanca. Never an offset written by hand: it depends on the time-zone data of the JDK,
    // which has moved Morocco between UTC+0 and UTC+1 from one release to the next
    private static Instant local(String localDateTime) {
        return LocalDateTime.parse(localDateTime).atZone(SchedulingConfig.ZONE).toInstant();
    }

    // The service with the clock stopped at this local time of Casablanca
    private AttendanceService at(String localDateTime) {
        Instant now = local(localDateTime);
        return new AttendanceService(repository, employeeService, leaveRequestRepository, CALENDAR, RULES,
                Mappers.getMapper(AttendanceMapper.class), Clock.fixed(now, SchedulingConfig.ZONE));
    }

    private void givenAmina() {
        when(employeeService.findOwnRecord("amina@example.com")).thenReturn(amina);
        when(employeeService.lockById(4L)).thenReturn(amina);
    }

    // An attendance of Amina checked in (and out) at these local times
    private Attendance attendance(String checkIn, String checkOut) {
        LocalDateTime in = LocalDateTime.parse(checkIn);
        Attendance attendance = Attendance.checkIn(amina, in.toLocalDate(),
                in.atZone(SchedulingConfig.ZONE).toInstant(), 0, AttendanceStatus.PRESENT);
        if (checkOut != null) {
            attendance.checkOut(LocalDateTime.parse(checkOut).atZone(SchedulingConfig.ZONE).toInstant(), 480, 0);
        }
        return attendance;
    }

    private static void assertStatus(Executable call, HttpStatus status, String reason) {
        assertThatThrownBy(call::execute)
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(status);
                    assertThat(e.getReason()).isEqualTo(reason);
                });
    }
}
