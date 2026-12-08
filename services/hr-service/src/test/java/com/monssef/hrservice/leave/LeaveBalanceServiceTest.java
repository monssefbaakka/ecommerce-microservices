package com.monssef.hrservice.leave;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.config.SchedulingConfig;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.leave.dto.LeaveBalanceDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaveBalanceServiceTest {

    @Mock
    private LeaveBalanceRepository repository;

    @Mock
    private LeaveRequestRepository requestRepository;

    @Mock
    private LeaveTypeService leaveTypeService;

    @Mock
    private EmployeeService employeeService;

    private LeaveBalanceService service;

    private final Employee amina = employee(4L, "amina@example.com", null);
    private final LeaveType annual = LeaveFixtures.annual(); // 18 days a year

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), SchedulingConfig.ZONE);
        service = new LeaveBalanceService(repository, requestRepository, leaveTypeService, employeeService, clock);
    }

    @Test
    void checkAvailable_shouldCountNothing_forATypeWithoutAllowance() {
        service.checkAvailable(amina, LeaveFixtures.sick(), Map.of(2026, 200));

        verifyNoInteractions(repository, requestRepository);
    }

    @Test
    void checkAvailable_shouldKeepTheDaysOfThePendingRequests() {
        when(repository.findByEmployeeIdAndLeaveTypeIdAndYear(4L, 1L, 2026)).thenReturn(Optional.empty());
        when(requestRepository.sumPendingDays(4L, 1L, 2026)).thenReturn(15);

        service.checkAvailable(amina, annual, Map.of(2026, 3));
        assertThatThrownBy(() -> service.checkAvailable(amina, annual, Map.of(2026, 4)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Insufficient leave balance for 2026: 3 day(s) available, 4 requested");
    }

    @Test
    void checkAvailable_shouldReadTheBalanceOfEachYear() {
        when(repository.findByEmployeeIdAndLeaveTypeIdAndYear(4L, 1L, 2026))
                .thenReturn(Optional.of(LeaveFixtures.balance(amina, annual, 2026, 17)));
        when(repository.findByEmployeeIdAndLeaveTypeIdAndYear(4L, 1L, 2027)).thenReturn(Optional.empty());

        // 1 day left in 2026, 18 in 2027: 2 days of December are too many, 2 of January are fine
        assertThatThrownBy(() -> service.checkAvailable(amina, annual, new TreeMap<>(Map.of(2026, 2, 2027, 2))))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("for 2026: 1 day(s) available, 2 requested");
        service.checkAvailable(amina, annual, new TreeMap<>(Map.of(2026, 1, 2027, 2)));
    }

    @Test
    void take_shouldOpenTheBalanceWithTheAllowanceOfTheType() {
        when(repository.findByEmployeeIdAndLeaveTypeIdAndYear(4L, 1L, 2027)).thenReturn(Optional.empty());
        when(repository.save(any(LeaveBalance.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.take(amina, annual, Map.of(2027, 5));

        ArgumentCaptor<LeaveBalance> captor = ArgumentCaptor.forClass(LeaveBalance.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getTotalDays()).isEqualTo(18);
        assertThat(captor.getValue().getUsedDays()).isEqualTo(5);
        assertThat(captor.getValue().getYear()).isEqualTo(2027);
    }

    @Test
    void take_shouldThrow409_whenTheBalanceHasNotEnoughLeft() {
        when(repository.findByEmployeeIdAndLeaveTypeIdAndYear(4L, 1L, 2026))
                .thenReturn(Optional.of(LeaveFixtures.balance(amina, annual, 2026, 16)));

        assertThatThrownBy(() -> service.take(amina, annual, Map.of(2026, 3)))
                .isInstanceOf(ResponseStatusException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void giveBack_shouldReturnTheDaysToTheBalance() {
        LeaveBalance balance = LeaveFixtures.balance(amina, annual, 2026, 5);
        when(repository.findByEmployeeIdAndLeaveTypeIdAndYear(4L, 1L, 2026)).thenReturn(Optional.of(balance));

        service.giveBack(amina, annual, Map.of(2026, 3));

        assertThat(balance.getUsedDays()).isEqualTo(2);
    }

    @Test
    void findMine_shouldListTheTypesWithAnAllowance_forTheCurrentYear() {
        LeaveType maternity = LeaveFixtures.leaveType(3L, "MATERNITY", "Congé de maternité", 70);
        when(employeeService.findOwnRecord("amina@example.com")).thenReturn(amina);
        when(leaveTypeService.findAllEntities()).thenReturn(List.of(annual, maternity, LeaveFixtures.sick()));
        when(repository.findByEmployeeIdAndYear(4L, 2026))
                .thenReturn(List.of(LeaveFixtures.balance(amina, annual, 2026, 5)));
        when(requestRepository.sumPendingDays(4L, 1L, 2026)).thenReturn(2);

        List<LeaveBalanceDTO> result = service.findMine("amina@example.com", null);

        assertThat(result).containsExactly(
                new LeaveBalanceDTO(1L, "ANNUAL", "Congé annuel", 2026, 18, 5, 2, 11),
                new LeaveBalanceDTO(3L, "MATERNITY", "Congé de maternité", 2026, 70, 0, 0, 70));
    }

    @Test
    void findByEmployee_shouldGoThroughTheVisibilityOfTheEmployee() {
        CurrentUser manager = new CurrentUser("manager@example.com", false);
        when(employeeService.findVisibleEntity(manager, 4L)).thenReturn(amina);
        when(leaveTypeService.findAllEntities()).thenReturn(List.of(annual));

        List<LeaveBalanceDTO> result = service.findByEmployee(manager, 4L, 2030);

        assertThat(result).extracting(LeaveBalanceDTO::getYear).containsExactly(2030);
        verify(repository).findByEmployeeIdAndYear(4L, 2030);
    }
}
