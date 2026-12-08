package com.monssef.hrservice.leave;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.calendar.WorkingDayCalendar;
import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.config.SchedulingConfig;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.leave.dto.LeaveRequestCreate;
import com.monssef.hrservice.leave.dto.LeaveRequestDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaveRequestServiceTest {

    // Tuesday 8 December 2026, in Casablanca
    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

    @Mock
    private LeaveRequestRepository repository;

    @Mock
    private EmployeeService employeeService;

    @Mock
    private LeaveTypeService leaveTypeService;

    @Mock
    private LeaveBalanceService balanceService;

    @Mock
    private LeaveEvents events;

    private LeaveRequestService service;

    // Hired on 2024-01-01 (EmployeeFixtures); Amina reports to the manager
    private final Employee manager = employee(1L, "manager@example.com", null);
    private final Employee amina = employee(4L, "amina@example.com", manager);
    private final LeaveType annual = LeaveFixtures.annual();

    private final CurrentUser asAmina = new CurrentUser("amina@example.com", false);
    private final CurrentUser asManager = new CurrentUser("manager@example.com", false);
    private final CurrentUser asOtherManager = new CurrentUser("other@example.com", false);
    private final CurrentUser asHr = new CurrentUser("hr@example.com", true);

    @BeforeEach
    void setUp() {
        WorkingDayCalendar calendar = new WorkingDayCalendar(
                Set.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), Set.of(MonthDay.of(1, 1)), Set.of());
        service = new LeaveRequestService(repository, employeeService, leaveTypeService, balanceService, calendar,
                Mappers.getMapper(LeaveRequestMapper.class), events, Clock.fixed(NOW, SchedulingConfig.ZONE));
    }

    // --- create ---

    @Test
    void create_shouldCountOnlyTheWorkingDays() {
        givenAminaAsks();

        LeaveRequestDTO result = service.create("amina@example.com", request("2026-12-21", "2026-12-27"));

        assertThat(result.getDaysCount()).isEqualTo(5); // Monday to Friday, not the week-end
        assertThat(result.getStatus()).isEqualTo(LeaveRequestStatus.PENDING);
        assertThat(result.getEmployeeName()).isEqualTo("First4 Last4");
        verify(balanceService).checkAvailable(amina, annual, Map.of(2026, 5));
    }

    @Test
    void create_shouldSplitALeaveAcrossTheNewYear() {
        givenAminaAsks();

        // Monday 28 to Thursday 31 December, then Monday 4 and Tuesday 5 January: the 1st is a holiday
        LeaveRequestDTO result = service.create("amina@example.com", request("2026-12-28", "2027-01-05"));

        assertThat(result.getDaysCount()).isEqualTo(6);
        assertThat(result.getDaysByYear()).isEqualTo(Map.of(2026, 4, 2027, 2));
        verify(balanceService).checkAvailable(amina, annual, Map.of(2026, 4, 2027, 2));
    }

    @Test
    void create_shouldThrow400_whenThereIsNoWorkingDay() {
        givenTheEmployeeAndType();

        assertStatus(() -> service.create("amina@example.com", request("2026-12-26", "2026-12-27")),
                HttpStatus.BAD_REQUEST, "No working day between 2026-12-26 and 2026-12-27");
        verify(repository, never()).save(any());
    }

    @Test
    void create_shouldThrow409_whenItOverlapsAnotherRequest() {
        givenTheEmployeeAndType();
        LeaveRequest approved = LeaveFixtures.request(7L, amina, annual, LeaveRequestStatus.APPROVED,
                "2026-12-24", "2026-12-25", Map.of(2026, 2));
        when(repository.findOverlapping(eq(4L), anyCollection(), eq(LocalDate.of(2026, 12, 21)),
                eq(LocalDate.of(2026, 12, 24)))).thenReturn(List.of(approved));

        assertStatus(() -> service.create("amina@example.com", request("2026-12-21", "2026-12-24")),
                HttpStatus.CONFLICT, "The leave overlaps your APPROVED request 7 (2026-12-24 to 2026-12-25)");
        verify(repository, never()).save(any());
    }

    @Test
    void create_shouldSaveNothing_whenTheBalanceIsInsufficient() {
        givenTheEmployeeAndType();
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient leave balance"))
                .when(balanceService).checkAvailable(any(), any(), any());

        assertStatus(() -> service.create("amina@example.com", request("2026-12-21", "2026-12-24")),
                HttpStatus.CONFLICT, "Insufficient leave balance");
        verify(repository, never()).save(any());
    }

    @Test
    void create_shouldThrow400_whenTheLeaveEndsBeforeItStarts() {
        givenTheEmployee();

        assertStatus(() -> service.create("amina@example.com", request("2026-12-24", "2026-12-21")),
                HttpStatus.BAD_REQUEST, "The leave ends before it starts");
    }

    @Test
    void create_shouldThrow400_beforeTheHireDate() {
        givenTheEmployee();

        assertStatus(() -> service.create("amina@example.com", request("2023-12-29", "2024-01-02")),
                HttpStatus.BAD_REQUEST, "The leave starts before your hire date (2024-01-01)");
    }

    @Test
    void create_shouldThrow409_onceTheEmployeeHasLeft() {
        amina.terminate(LocalDate.of(2026, 11, 30));
        givenTheEmployee();

        assertStatus(() -> service.create("amina@example.com", request("2026-12-21", "2026-12-24")),
                HttpStatus.CONFLICT, "You have left the company");
    }

    // --- approve, reject ---

    @Test
    void approve_byTheDirectManager_shouldTakeTheDaysAndWriteTheEvent() {
        LeaveRequest leave = givenRequest(LeaveRequestStatus.PENDING, "2026-12-21", "2026-12-24");

        LeaveRequestDTO result = service.approve(asManager, 9L, " Bonnes vacances ");

        assertThat(result.getStatus()).isEqualTo(LeaveRequestStatus.APPROVED);
        assertThat(result.getReviewedBy()).isEqualTo("manager@example.com");
        assertThat(result.getReviewedAt()).isEqualTo(NOW);
        assertThat(result.getReviewComment()).isEqualTo("Bonnes vacances");
        verify(employeeService).lockById(4L);
        verify(balanceService).take(amina, annual, Map.of(2026, 4));
        verify(events).approved(leave);
    }

    @Test
    void approve_byHrAdmin_shouldBeAccepted() {
        givenRequest(LeaveRequestStatus.PENDING, "2026-12-21", "2026-12-24");

        assertThat(service.approve(asHr, 9L, null).getReviewComment()).isNull();
    }

    @Test
    void approve_shouldThrow404_forAManagerOfAnotherTeam() {
        givenRequest(LeaveRequestStatus.PENDING, "2026-12-21", "2026-12-24");

        assertThatThrownBy(() -> service.approve(asOtherManager, 9L, null))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(balanceService, events);
    }

    @Test
    void approve_shouldThrow403_onTheirOwnRequest_evenForHrAdmin() {
        givenRequest(LeaveRequestStatus.PENDING, "2026-12-21", "2026-12-24");

        assertStatus(() -> service.approve(new CurrentUser("AMINA@example.com", true), 9L, null),
                HttpStatus.FORBIDDEN, "You cannot review your own leave request");
    }

    @Test
    void approve_shouldThrow409_onARequestAlreadyDecided() {
        givenRequest(LeaveRequestStatus.REJECTED, "2026-12-21", "2026-12-24");

        assertStatus(() -> service.approve(asManager, 9L, null), HttpStatus.CONFLICT, "already REJECTED");
        verifyNoInteractions(balanceService, events);
    }

    @Test
    void reject_shouldNeedAComment() {
        assertStatus(() -> service.reject(asManager, 9L, "  "), HttpStatus.BAD_REQUEST, "A rejection needs a comment");
    }

    @Test
    void reject_shouldTakeNoDaysAndWriteNoEvent() {
        givenRequest(LeaveRequestStatus.PENDING, "2026-12-21", "2026-12-24");

        LeaveRequestDTO result = service.reject(asManager, 9L, "Clôture annuelle");

        assertThat(result.getStatus()).isEqualTo(LeaveRequestStatus.REJECTED);
        assertThat(result.getReviewComment()).isEqualTo("Clôture annuelle");
        verifyNoInteractions(balanceService, events);
    }

    // --- cancel ---

    @Test
    void cancel_aPendingRequest_shouldGiveNothingBack() {
        givenRequest(LeaveRequestStatus.PENDING, "2026-12-21", "2026-12-24");

        assertThat(service.cancel(asAmina, 9L).getStatus()).isEqualTo(LeaveRequestStatus.CANCELLED);
        verify(balanceService, never()).giveBack(any(), any(), any());
    }

    @Test
    void cancel_anApprovedLeaveNotStarted_shouldGiveItsDaysBack() {
        givenRequest(LeaveRequestStatus.APPROVED, "2026-12-09", "2026-12-11");

        service.cancel(asHr, 9L);

        verify(balanceService).giveBack(amina, annual, Map.of(2026, 4));
    }

    @Test
    void cancel_shouldThrow409_onceTheLeaveHasStarted() {
        givenRequest(LeaveRequestStatus.APPROVED, "2026-12-08", "2026-12-11");

        assertStatus(() -> service.cancel(asAmina, 9L), HttpStatus.CONFLICT, "it can no longer be cancelled");
        verifyNoInteractions(balanceService);
    }

    @Test
    void cancel_shouldThrow403_forTheManager() {
        givenRequest(LeaveRequestStatus.PENDING, "2026-12-21", "2026-12-24");

        assertStatus(() -> service.cancel(asManager, 9L), HttpStatus.FORBIDDEN,
                "Only the employee or HR_ADMIN cancels a leave request");
    }

    @Test
    void cancel_shouldThrow404_forAnyoneElse() {
        givenRequest(LeaveRequestStatus.PENDING, "2026-12-21", "2026-12-24");

        assertThatThrownBy(() -> service.cancel(asOtherManager, 9L)).isInstanceOf(ResourceNotFoundException.class);
    }

    // --- read ---

    @Test
    void findById_shouldThrow404_forAnEmployeeOutsideTheRequest() {
        givenRequest(LeaveRequestStatus.PENDING, "2026-12-21", "2026-12-24");

        assertThat(service.findById(asManager, 9L).getId()).isEqualTo(9L);
        assertThatThrownBy(() -> service.findById(asOtherManager, 9L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Leave request with id 9 not found");
    }

    @Test
    void findAll_shouldNarrowAManagerToTheirDirectReports() {
        PageRequest page = PageRequest.of(0, 20, Sort.by("startDate"));
        when(employeeService.findOwnRecord("manager@example.com")).thenReturn(manager);
        when(repository.search(null, 1L, LeaveRequestStatus.PENDING, page)).thenReturn(Page.empty());

        service.findAll(asManager, null, LeaveRequestStatus.PENDING, page);

        verify(repository).search(null, 1L, LeaveRequestStatus.PENDING, page);
    }

    @Test
    void findAll_shouldLetHrAdminSeeEveryRequest() {
        PageRequest page = PageRequest.of(0, 20);
        when(repository.search(4L, null, null, page)).thenReturn(new PageImpl<>(List.of()));

        service.findAll(asHr, 4L, null, page);

        verifyNoInteractions(employeeService);
    }

    @Test
    void findMine_shouldThrow400_onAnUnknownSort() {
        assertStatus(() -> service.findMine("amina@example.com", null, PageRequest.of(0, 20, Sort.by("employee.email"))),
                HttpStatus.BAD_REQUEST, "Invalid sort property: employee.email");
    }

    private void givenTheEmployee() {
        when(employeeService.findOwnRecord("amina@example.com")).thenReturn(amina);
        when(employeeService.lockById(4L)).thenReturn(amina);
    }

    private void givenTheEmployeeAndType() {
        givenTheEmployee();
        when(leaveTypeService.findEntityById(1L)).thenReturn(annual);
    }

    private void givenAminaAsks() {
        givenTheEmployeeAndType();
        when(repository.save(any(LeaveRequest.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private LeaveRequest givenRequest(LeaveRequestStatus status, String start, String end) {
        LeaveRequest leave = LeaveFixtures.request(9L, amina, annual, status, start, end, Map.of(2026, 4));
        when(repository.findById(9L)).thenReturn(Optional.of(leave));
        return leave;
    }

    private static LeaveRequestCreate request(String start, String end) {
        return LeaveRequestCreate.builder()
                .leaveTypeId(1L)
                .startDate(LocalDate.parse(start))
                .endDate(LocalDate.parse(end))
                .build();
    }

    private static void assertStatus(Runnable call, HttpStatus status, String message) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(status))
                .hasMessageContaining(message);
    }
}
