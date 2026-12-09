package com.monssef.hrservice.attendance;

import com.monssef.hrservice.attendance.dto.AttendanceDayDTO;
import com.monssef.hrservice.attendance.dto.AttendanceSummaryDTO;
import com.monssef.hrservice.attendance.dto.AvailabilityDTO;
import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.calendar.WorkingDayCalendar;
import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.config.SchedulingConfig;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.leave.LeaveFixtures;
import com.monssef.hrservice.leave.LeaveRequest;
import com.monssef.hrservice.leave.LeaveRequestRepository;
import com.monssef.hrservice.leave.LeaveRequestStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The days an employee makes, read back: history, monthly summary, availability
@ExtendWith(MockitoExtension.class)
class AttendanceDaysServiceTest {

    private static final AttendanceRules RULES = new AttendanceRules(LocalTime.of(9, 0), Duration.ofMinutes(10),
            Duration.ofHours(8), Duration.ofHours(1), Duration.ofHours(6));

    // Week-end on Saturday and Sunday, 1 January off every year: no holiday in December
    private static final WorkingDayCalendar CALENDAR = new WorkingDayCalendar(
            Set.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), Set.of(MonthDay.of(1, 1)), Set.of());

    // Wednesday 9 December 2026, noon in Casablanca
    private static final Instant NOW = LocalDateTime.parse("2026-12-09T12:00:00")
            .atZone(SchedulingConfig.ZONE).toInstant();

    @Mock
    private AttendanceRepository repository;

    @Mock
    private EmployeeService employeeService;

    @Mock
    private LeaveRequestRepository leaveRequestRepository;

    private AttendanceService service;

    // Hired on 2024-01-01 (EmployeeFixtures)
    private final Employee manager = employee(1L, "manager@example.com", null);
    private final Employee amina = employee(4L, "amina@example.com", manager);

    private final CurrentUser asManager = new CurrentUser("manager@example.com", false);

    @BeforeEach
    void setUp() {
        service = new AttendanceService(repository, employeeService, leaveRequestRepository, CALENDAR, RULES,
                Mappers.getMapper(AttendanceMapper.class), Clock.fixed(NOW, SchedulingConfig.ZONE));
    }

    // --- history ---

    @Test
    void findMine_shouldMixTheDaysCheckedIn_theLeaveAndTheAbsences() {
        givenAmina();
        givenTheFirstDaysOfDecember();

        List<AttendanceDayDTO> days = service.findMine("amina@example.com", LocalDate.of(2026, 11, 30), null);

        assertThat(days).extracting(AttendanceDayDTO::getDate, AttendanceDayDTO::getStatus).containsExactly(
                tuple(LocalDate.of(2026, 11, 30), AttendanceStatus.PRESENT),
                tuple(LocalDate.of(2026, 12, 1), AttendanceStatus.LATE),
                tuple(LocalDate.of(2026, 12, 2), AttendanceStatus.ON_LEAVE),
                tuple(LocalDate.of(2026, 12, 3), AttendanceStatus.ON_LEAVE),
                tuple(LocalDate.of(2026, 12, 4), AttendanceStatus.ABSENT),
                tuple(LocalDate.of(2026, 12, 5), AttendanceStatus.PRESENT),   // a Saturday, checked in
                // Sunday 6 left out: nobody expected
                tuple(LocalDate.of(2026, 12, 7), AttendanceStatus.ABSENT),
                tuple(LocalDate.of(2026, 12, 8), AttendanceStatus.PRESENT),
                tuple(LocalDate.of(2026, 12, 9), AttendanceStatus.PRESENT));  // today, still there
        assertThat(days.get(1).getLateMinutes()).isEqualTo(25);
        assertThat(days.get(2).getCheckIn()).isNull();
    }

    @Test
    void findMine_shouldReadFromTheFirstOfTheMonthToToday_byDefault() {
        givenAmina();

        service.findMine("amina@example.com", null, null);

        verify(repository).findByEmployeeIdAndWorkDateBetweenOrderByWorkDate(4L, LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 9));
    }

    @Test
    void findMine_shouldNotCountTodayAbsent_beforeACheckIn() {
        givenAmina();

        assertThat(service.findMine("amina@example.com", LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 31)))
                .isEmpty();
    }

    @Test
    void findMine_shouldStopAtTheHireDateAndTheTermination() {
        amina.setHireDate(LocalDate.of(2026, 12, 3));
        amina.terminate(LocalDate.of(2026, 12, 7));
        givenAmina();

        List<AttendanceDayDTO> days = service.findMine("amina@example.com", LocalDate.of(2026, 11, 1), null);

        verify(repository).findByEmployeeIdAndWorkDateBetweenOrderByWorkDate(4L, LocalDate.of(2026, 12, 3),
                LocalDate.of(2026, 12, 7));
        assertThat(days).extracting(AttendanceDayDTO::getDate).containsExactly(
                LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 7));
    }

    @Test
    void findMine_shouldThrow400_onAnEndBeforeTheStart() {
        givenAmina();

        assertStatus(() -> service.findMine("amina@example.com", LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 7)),
                HttpStatus.BAD_REQUEST, "to (2026-12-07) is before from (2026-12-08)");
    }

    @Test
    void findMine_shouldThrow400_overMoreThan366Days() {
        givenAmina();

        service.findMine("amina@example.com", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1)); // 366 days
        assertStatus(() -> service.findMine("amina@example.com", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 2)),
                HttpStatus.BAD_REQUEST, "At most 366 days at a time");
    }

    @Test
    void findByEmployee_shouldOnlyReadAnEmployeeTheViewerMaySee() {
        when(employeeService.findVisibleEntity(asManager, 7L)).thenThrow(new ResourceNotFoundException("Employee", 7L));

        assertThatThrownBy(() -> service.findByEmployee(asManager, 7L, null, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // --- summary ---

    @Test
    void summarize_shouldAddUpTheMonthToToday() {
        when(employeeService.findVisibleEntity(asManager, 4L)).thenReturn(amina);
        givenTheFirstDaysOfDecember();

        AttendanceSummaryDTO summary = service.summarizeByEmployee(asManager, 4L, YearMonth.of(2026, 12));

        assertThat(summary.getEmployeeName()).isEqualTo("First4 Last4");
        assertThat(summary.getMonth()).isEqualTo("2026-12");
        assertThat(summary.getWorkingDays()).isEqualTo(23);     // the whole month, Tuesday 1 to Thursday 31
        assertThat(summary.getPresentDays()).isEqualTo(4);      // 1, 5 (Saturday), 8 and today
        assertThat(summary.getLateDays()).isEqualTo(1);
        assertThat(summary.getLateMinutes()).isEqualTo(25);
        assertThat(summary.getLeaveDays()).isEqualTo(2);
        assertThat(summary.getAbsentDays()).isEqualTo(2);       // 4 and 7
        assertThat(summary.getWorkedMinutes()).isEqualTo(480 + 180);
        assertThat(summary.getOvertimeMinutes()).isEqualTo(180);
        assertThat(summary.getMissingCheckOuts()).isEqualTo(1); // the 8th; today is not over
    }

    @Test
    void summarize_shouldBeTheCurrentMonth_byDefault() {
        givenAmina();

        assertThat(service.summarizeMine("amina@example.com", null).getMonth()).isEqualTo("2026-12");
    }

    @Test
    void summarize_shouldCountNothing_beforeTheHireDate() {
        amina.setHireDate(LocalDate.of(2027, 1, 4));
        givenAmina();

        AttendanceSummaryDTO summary = service.summarizeMine("amina@example.com", YearMonth.of(2026, 11));

        assertThat(summary.getWorkingDays()).isZero();
        assertThat(summary.getAbsentDays()).isZero();
    }

    @Test
    void summarize_shouldCountTheWorkingDaysUpToTheTermination() {
        amina.terminate(LocalDate.of(2026, 11, 13));
        givenAmina();

        AttendanceSummaryDTO summary = service.summarizeMine("amina@example.com", YearMonth.of(2026, 11));

        // Monday 2 to Friday 13 November: 10 working days, none checked in
        assertThat(summary.getWorkingDays()).isEqualTo(10);
        assertThat(summary.getAbsentDays()).isEqualTo(10);
    }

    // --- availability ---

    @Test
    void availability_shouldBePresent_checkedInAndStillThere() {
        givenVisibleAmina();
        when(repository.findByEmployeeIdAndWorkDate(4L, LocalDate.of(2026, 12, 9)))
                .thenReturn(Optional.of(attendance("2026-12-09T08:50:00", null, 0, null, null)));

        AvailabilityDTO result = service.availability(asManager, 4L, null);

        assertThat(result.getDate()).isEqualTo(LocalDate.of(2026, 12, 9));
        assertThat(result.isAvailable()).isTrue();
        assertThat(result.getReason()).isEqualTo(AvailabilityReason.PRESENT);
    }

    @Test
    void availability_shouldNotBe_onceCheckedOutToday() {
        givenVisibleAmina();
        when(repository.findByEmployeeIdAndWorkDate(4L, LocalDate.of(2026, 12, 9)))
                .thenReturn(Optional.of(attendance("2026-12-09T08:00:00", "2026-12-09T11:30:00", 0, 210, 0)));

        assertUnavailable(service.availability(asManager, 4L, null), AvailabilityReason.CHECKED_OUT);
    }

    @Test
    void availability_shouldNotBe_beforeACheckInToday() {
        givenVisibleAmina();

        assertUnavailable(service.availability(asManager, 4L, null), AvailabilityReason.NOT_CHECKED_IN);
    }

    @Test
    void availability_shouldNotBe_onADayOfLeave() {
        givenVisibleAmina();
        when(leaveRequestRepository.findOverlapping(eq(4L), eq(Set.of(LeaveRequestStatus.APPROVED)),
                eq(LocalDate.of(2026, 12, 9)), eq(LocalDate.of(2026, 12, 9))))
                .thenReturn(List.of(leave("2026-12-07", "2026-12-11")));

        assertUnavailable(service.availability(asManager, 4L, null), AvailabilityReason.ON_LEAVE);
    }

    @Test
    void availability_ofAPastDay_shouldSayWhetherTheyCame() {
        givenVisibleAmina();
        when(repository.findByEmployeeIdAndWorkDate(4L, LocalDate.of(2026, 12, 7)))
                .thenReturn(Optional.of(attendance("2026-12-07T09:00:00", "2026-12-07T18:00:00", 0, 480, 0)));

        AvailabilityDTO came = service.availability(asManager, 4L, LocalDate.of(2026, 12, 7));

        assertThat(came.isAvailable()).isTrue();
        assertThat(came.getReason()).isEqualTo(AvailabilityReason.PRESENT);
        assertUnavailable(service.availability(asManager, 4L, LocalDate.of(2026, 12, 8)), AvailabilityReason.ABSENT);
        assertUnavailable(service.availability(asManager, 4L, LocalDate.of(2026, 12, 6)), AvailabilityReason.DAY_OFF);
    }

    @Test
    void availability_shouldNotBe_outsideTheEmployment() {
        amina.terminate(LocalDate.of(2026, 12, 4));
        givenVisibleAmina();

        assertUnavailable(service.availability(asManager, 4L, LocalDate.of(2023, 12, 29)),
                AvailabilityReason.NOT_EMPLOYED);
        assertUnavailable(service.availability(asManager, 4L, null), AvailabilityReason.NOT_EMPLOYED);
    }

    @Test
    void availability_shouldThrow400_inTheFuture() {
        givenVisibleAmina();

        assertStatus(() -> service.availability(asManager, 4L, LocalDate.of(2026, 12, 10)),
                HttpStatus.BAD_REQUEST, "Presence is only known up to today (2026-12-09)");
    }

    // --- helpers ---

    private void givenAmina() {
        when(employeeService.findOwnRecord("amina@example.com")).thenReturn(amina);
    }

    private void givenVisibleAmina() {
        when(employeeService.findVisibleEntity(asManager, 4L)).thenReturn(amina);
    }

    /**
     * Monday 30 November on time, Tuesday 1 December 25 minutes late, on leave Wednesday 2 and Thursday 3, nothing
     * on Friday 4, three hours on Saturday 5, nothing on Monday 7, Tuesday 8 never checked out, here today.
     */
    private void givenTheFirstDaysOfDecember() {
        List<Attendance> checkedIn = List.of(
                attendance("2026-11-30T08:55:00", "2026-11-30T18:00:00", 0, 485, 5),
                attendance("2026-12-01T09:25:00", "2026-12-01T18:25:00", 25, 480, 0),
                attendance("2026-12-05T10:00:00", "2026-12-05T13:00:00", 0, 180, 180),
                attendance("2026-12-08T09:00:00", null, 0, null, null),
                attendance("2026-12-09T08:58:00", null, 0, null, null));
        when(repository.findByEmployeeIdAndWorkDateBetweenOrderByWorkDate(eq(4L), any(), any()))
                .thenAnswer(invocation -> {
                    LocalDate first = invocation.getArgument(1);
                    LocalDate last = invocation.getArgument(2);
                    return checkedIn.stream()
                            .filter(a -> !a.getWorkDate().isBefore(first) && !a.getWorkDate().isAfter(last))
                            .toList();
                });
        when(leaveRequestRepository.findOverlapping(eq(4L), anyCollection(), any(), any()))
                .thenReturn(List.of(leave("2026-12-02", "2026-12-03")));
    }

    private LeaveRequest leave(String start, String end) {
        return LeaveFixtures.request(9L, amina, LeaveFixtures.annual(), LeaveRequestStatus.APPROVED, start, end,
                Map.of(2026, 2));
    }

    // A day of Amina, checked in (and out) at these local times
    private Attendance attendance(String checkIn, String checkOut, int late, Integer worked, Integer overtime) {
        LocalDateTime in = LocalDateTime.parse(checkIn);
        Attendance attendance = Attendance.checkIn(amina, in.toLocalDate(),
                in.atZone(SchedulingConfig.ZONE).toInstant(), late, RULES.statusOf(late));
        if (checkOut != null) {
            attendance.checkOut(LocalDateTime.parse(checkOut).atZone(SchedulingConfig.ZONE).toInstant(), worked,
                    overtime);
        }
        return attendance;
    }

    private static void assertUnavailable(AvailabilityDTO result, AvailabilityReason reason) {
        assertThat(result.isAvailable()).isFalse();
        assertThat(result.getReason()).isEqualTo(reason);
    }

    private static void assertStatus(org.junit.jupiter.api.function.Executable call, HttpStatus status,
                                     String reason) {
        assertThatThrownBy(call::execute)
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(status);
                    assertThat(e.getReason()).isEqualTo(reason);
                });
    }
}
