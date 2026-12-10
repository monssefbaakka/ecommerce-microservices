package com.monssef.hrservice.employee;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.contract.Contract;
import com.monssef.hrservice.contract.ContractRepository;
import com.monssef.hrservice.contract.ContractType;
import com.monssef.hrservice.employee.dto.EmployeeDTO;
import com.monssef.hrservice.employee.dto.EmployeeRequest;
import com.monssef.hrservice.onboarding.Checklists;
import com.monssef.hrservice.position.PositionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static com.monssef.hrservice.employee.EmployeeFixtures.position;
import static com.monssef.hrservice.employee.EmployeeFixtures.request;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeeServiceTest {

    private static final Pageable PAGE = PageRequest.of(0, 20);
    private static final CurrentUser HR_ADMIN = new CurrentUser("hr@example.com", true);
    private static final CurrentUser MANAGER = new CurrentUser("manager@example.com", false);

    @Mock
    private EmployeeRepository repository;

    @Mock
    private PositionService positionService;

    @Mock
    private ContractRepository contractRepository;

    @Mock
    private Checklists checklists;

    @Mock
    private EmployeeEvents events;

    @Spy
    private EmployeeMapper mapper = Mappers.getMapper(EmployeeMapper.class);

    @InjectMocks
    private EmployeeService service;

    private final Employee manager = employee(1L, "manager@example.com", null);
    private final Employee report = employee(2L, "report@example.com", manager);
    private final Employee stranger = employee(3L, "stranger@example.com", null);

    // --- Reading: HR_ADMIN everything, a MANAGER their team ---

    @Test
    void findAll_shouldNotFilterOnTheManager_forHrAdmin() {
        when(repository.search(isNull(), isNull(), isNull(), eq(""), eq(PAGE)))
                .thenReturn(page(manager, report, stranger));

        Page<EmployeeDTO> result = service.findAll(HR_ADMIN, null, null, null, PAGE);

        assertThat(result.getContent()).hasSize(3);
        verify(repository, never()).findByEmailIgnoreCase(any());
    }

    @Test
    void findAll_shouldOnlyGiveTheDirectReports_forAManager() {
        when(repository.findByEmailIgnoreCase("manager@example.com")).thenReturn(Optional.of(manager));
        when(repository.search(10L, EmployeeStatus.ACTIVE, 1L, "ali", PAGE)).thenReturn(page(report));

        Page<EmployeeDTO> result = service.findAll(MANAGER, 10L, EmployeeStatus.ACTIVE, "  ali ", PAGE);

        assertThat(result.getContent()).extracting(EmployeeDTO::getId).containsExactly(2L);
    }

    @Test
    void findAll_shouldThrow404_whenTheManagerHasNoRecord() {
        when(repository.findByEmailIgnoreCase("manager@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findAll(MANAGER, null, null, null, PAGE))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("No employee record for account manager@example.com");
    }

    @Test
    void findAll_shouldThrow400_onASortPropertyOutsideTheList() {
        Pageable byManagerEmail = PageRequest.of(0, 20, Sort.by("manager.email"));

        assertThatThrownBy(() -> service.findAll(HR_ADMIN, null, null, null, byManagerEmail))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Invalid sort property: manager.email");
        verify(repository, never()).search(any(), any(), any(), any(), any());
    }

    @Test
    void findById_shouldGiveAnyRecord_toHrAdmin() {
        when(repository.findById(3L)).thenReturn(Optional.of(stranger));

        assertThat(service.findById(HR_ADMIN, 3L).getEmail()).isEqualTo("stranger@example.com");
    }

    @Test
    void findById_shouldGiveADirectReport_toTheirManager() {
        when(repository.findById(2L)).thenReturn(Optional.of(report));
        when(repository.findByEmailIgnoreCase("manager@example.com")).thenReturn(Optional.of(manager));

        EmployeeDTO result = service.findById(MANAGER, 2L);

        assertThat(result.getManagerId()).isEqualTo(1L);
        assertThat(result.getManagerName()).isEqualTo("First1 Last1");
    }

    @Test
    void findById_shouldGiveTheManagerTheirOwnRecord() {
        when(repository.findById(1L)).thenReturn(Optional.of(manager));
        when(repository.findByEmailIgnoreCase("manager@example.com")).thenReturn(Optional.of(manager));

        assertThat(service.findById(MANAGER, 1L).getId()).isEqualTo(1L);
    }

    @Test
    void findById_shouldThrow404_forSomeoneOutsideTheTeam() {
        when(repository.findById(3L)).thenReturn(Optional.of(stranger));
        when(repository.findByEmailIgnoreCase("manager@example.com")).thenReturn(Optional.of(manager));

        assertThatThrownBy(() -> service.findById(MANAGER, 3L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Employee with id 3 not found");
    }

    @Test
    void findMe_shouldMapPositionAndDepartment() {
        when(repository.findByEmailIgnoreCase("report@example.com")).thenReturn(Optional.of(report));

        EmployeeDTO result = service.findMe("report@example.com");

        assertThat(result.getPositionTitle()).isEqualTo("Accountant");
        assertThat(result.getDepartmentName()).isEqualTo("Finance");
        assertThat(result.getStatus()).isEqualTo(EmployeeStatus.ACTIVE);
    }

    // --- Creating ---

    @Test
    void create_shouldSaveAnActiveEmployeeWithPositionAndManager() {
        when(positionService.findEntityById(3L)).thenReturn(position(3L));
        when(repository.findById(1L)).thenReturn(Optional.of(manager));
        when(repository.save(any(Employee.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.create(request("E-0042", "amina@example.com", 1L));

        ArgumentCaptor<Employee> captor = ArgumentCaptor.forClass(Employee.class);
        verify(repository).save(captor.capture());
        Employee saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(saved.getManager()).isSameAs(manager);
        assertThat(saved.getPosition().getId()).isEqualTo(3L);
        assertThat(saved.getHireDate()).isEqualTo(LocalDate.of(2024, 9, 1));
        verify(checklists).onboard(saved);
        verify(events).created(saved);
    }

    @Test
    void create_shouldThrow409_whenEmployeeNumberAlreadyUsed() {
        when(repository.existsByEmployeeNumber("E-0042")).thenReturn(true);

        assertStatus(() -> service.create(request("E-0042", "amina@example.com", null)), HttpStatus.CONFLICT);
        verify(repository, never()).save(any());
    }

    @Test
    void create_shouldThrow409_whenEmailAlreadyUsed() {
        when(repository.existsByEmailIgnoreCase("amina@example.com")).thenReturn(true);

        assertStatus(() -> service.create(request("E-0042", "amina@example.com", null)), HttpStatus.CONFLICT);
    }

    @Test
    void create_shouldThrow409_whenTheManagerHasLeft() {
        manager.setStatus(EmployeeStatus.TERMINATED);
        when(repository.findById(1L)).thenReturn(Optional.of(manager));

        assertStatus(() -> service.create(request("E-0042", "amina@example.com", 1L)), HttpStatus.CONFLICT);
        verify(repository, never()).save(any());
        verify(checklists, never()).onboard(any());
        verify(events, never()).created(any());
    }

    // --- Updating ---

    @Test
    void createAndUpdate_shouldKeepTheDependents_zeroWhenLeftOut() {
        when(positionService.findEntityById(3L)).thenReturn(position(3L));
        when(repository.save(any(Employee.class))).thenAnswer(invocation -> invocation.getArgument(0));
        EmployeeRequest request = request("E-0042", "amina@example.com", null);
        request.setDependents(2);

        assertThat(service.create(request).getDependents()).isEqualTo(2);

        stranger.setDependents(3);
        when(repository.findById(3L)).thenReturn(Optional.of(stranger));
        service.update(3L, request("E-3", "stranger@example.com", null)); // a PUT without dependents

        assertThat(stranger.getDependents()).isZero();
    }

    @Test
    void update_shouldChangeTheManagedEntity() {
        when(repository.findById(3L)).thenReturn(Optional.of(stranger));
        when(repository.findById(1L)).thenReturn(Optional.of(manager));
        when(positionService.findEntityById(3L)).thenReturn(position(3L));

        EmployeeDTO result = service.update(3L, request("E-3", "new@example.com", 1L));

        assertThat(stranger.getEmail()).isEqualTo("new@example.com");
        assertThat(stranger.getManager()).isSameAs(manager);
        assertThat(result.getFirstName()).isEqualTo("Amina");
        verify(repository, never()).existsByEmployeeNumber(any()); // number kept
        verify(repository).existsByEmailIgnoreCase("new@example.com");
    }

    @Test
    void update_shouldThrow400_whenTheEmployeeWouldBeTheirOwnManager() {
        when(repository.findById(1L)).thenReturn(Optional.of(manager));

        assertStatus(() -> service.update(1L, request("E-1", "manager@example.com", 1L)), HttpStatus.BAD_REQUEST);
    }

    @Test
    void update_shouldThrow409_whenTheNewManagerIsInTheirTeam() {
        // manager <- report: report cannot become the manager of manager
        when(repository.findById(1L)).thenReturn(Optional.of(manager));
        when(repository.findById(2L)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> service.update(1L, request("E-1", "manager@example.com", 2L)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Employee 1 already manages employee 2");
        assertThat(manager.getManager()).isNull();
    }

    @Test
    void update_shouldThrow409_whenTheEmployeeHasLeft() {
        stranger.setStatus(EmployeeStatus.TERMINATED);
        when(repository.findById(3L)).thenReturn(Optional.of(stranger));

        assertStatus(() -> service.update(3L, request("E-3", "stranger@example.com", null)), HttpStatus.CONFLICT);
    }

    @Test
    void update_shouldThrow409_whenTheHireDateMovesPastAContractStart() {
        when(repository.findById(3L)).thenReturn(Optional.of(stranger)); // hired on 2024-01-01
        when(contractRepository.existsByEmployeeIdAndStartDateBefore(3L, LocalDate.of(2024, 9, 1))).thenReturn(true);

        assertThatThrownBy(() -> service.update(3L, request("E-3", "stranger@example.com", null)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Employee 3 has a contract starting before 2024-09-01");
        assertThat(stranger.getHireDate()).isEqualTo(LocalDate.of(2024, 1, 1));
    }

    @Test
    void update_shouldAllowTheSameEmailWithAnotherCase() {
        when(repository.findById(3L)).thenReturn(Optional.of(stranger));
        when(positionService.findEntityById(3L)).thenReturn(position(3L));

        service.update(3L, request("E-3", "STRANGER@example.com", null));

        verify(repository, never()).existsByEmailIgnoreCase(any());
    }

    // --- Leaving the company ---

    @Test
    void terminate_shouldEndTheContractsRunningPastTheDate() {
        Contract past = contract(1L, "2024-01-01", "2024-06-30");
        Contract current = contract(2L, "2024-07-01", null);
        when(repository.findForUpdateById(3L)).thenReturn(Optional.of(stranger));
        when(contractRepository.findByEmployeeIdOrderByStartDateDesc(3L)).thenReturn(List.of(current, past));

        EmployeeDTO result = service.terminate(3L, LocalDate.of(2026, 12, 31));

        assertThat(result.getStatus()).isEqualTo(EmployeeStatus.TERMINATED);
        assertThat(result.getTerminationDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(current.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(past.getEndDate()).isEqualTo(LocalDate.of(2024, 6, 30)); // left alone
        verify(checklists).offboard(stranger);
        verify(events).terminated(stranger);
    }

    @Test
    void terminate_shouldThrow409_whileTheyStillManageActiveEmployees() {
        when(repository.findForUpdateById(1L)).thenReturn(Optional.of(manager));
        when(repository.countByManagerIdAndStatus(1L, EmployeeStatus.ACTIVE)).thenReturn(2L);

        assertThatThrownBy(() -> service.terminate(1L, LocalDate.of(2026, 12, 31)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Employee 1 still manages 2 active employee(s)");
        assertThat(manager.isActive()).isTrue();
        verify(checklists, never()).offboard(any());
        verify(events, never()).terminated(any());
    }

    @Test
    void terminate_shouldThrow409_whenAContractStartsAfterTheDate() {
        when(repository.findForUpdateById(3L)).thenReturn(Optional.of(stranger));
        when(contractRepository.findByEmployeeIdOrderByStartDateDesc(3L))
                .thenReturn(List.of(contract(5L, "2027-01-01", null)));

        assertThatThrownBy(() -> service.terminate(3L, LocalDate.of(2026, 12, 31)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Contract 5 only starts on 2027-01-01");
        assertThat(stranger.isActive()).isTrue();
    }

    @Test
    void terminate_shouldThrow400_beforeTheHireDate() {
        when(repository.findForUpdateById(3L)).thenReturn(Optional.of(stranger)); // hired on 2024-01-01

        assertStatus(() -> service.terminate(3L, LocalDate.of(2023, 12, 31)), HttpStatus.BAD_REQUEST);
    }

    @Test
    void terminate_shouldThrow409_whenAlreadyGone() {
        stranger.terminate(LocalDate.of(2025, 1, 31));
        when(repository.findForUpdateById(3L)).thenReturn(Optional.of(stranger));

        assertStatus(() -> service.terminate(3L, LocalDate.of(2026, 12, 31)), HttpStatus.CONFLICT);
        assertThat(stranger.getTerminationDate()).isEqualTo(LocalDate.of(2025, 1, 31));
        verify(checklists, never()).offboard(any()); // made when they left the first time
        verify(events, never()).terminated(any());
    }

    private Contract contract(Long id, String start, String end) {
        Contract contract = new Contract();
        contract.setId(id);
        contract.setType(end == null ? ContractType.PERMANENT : ContractType.FIXED_TERM);
        contract.setStartDate(LocalDate.parse(start));
        contract.setEndDate(end == null ? null : LocalDate.parse(end));
        return contract;
    }

    private void assertStatus(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, HttpStatus status) {
        assertThatThrownBy(call)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(status));
    }

    private Page<Employee> page(Employee... employees) {
        return new PageImpl<>(List.of(employees), PAGE, employees.length);
    }
}
