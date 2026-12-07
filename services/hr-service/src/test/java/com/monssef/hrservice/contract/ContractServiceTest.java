package com.monssef.hrservice.contract;

import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.contract.dto.ContractDTO;
import com.monssef.hrservice.contract.dto.ContractRequest;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.employee.EmployeeStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static com.monssef.hrservice.contract.ContractTest.contract;
import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContractServiceTest {

    @Mock
    private ContractRepository repository;

    @Mock
    private EmployeeService employeeService;

    @Spy
    private ContractMapper mapper = Mappers.getMapper(ContractMapper.class);

    @InjectMocks
    private ContractService service;

    // Hired on 2024-01-01 (EmployeeFixtures)
    private final Employee employee = employee(4L, "amina@example.com", null);

    @Test
    void create_shouldSaveAPermanentContractOnTheLockedEmployee() {
        when(employeeService.lockById(4L)).thenReturn(employee);
        when(repository.findByEmployeeIdOrderByStartDateDesc(4L)).thenReturn(List.of());
        when(repository.save(any(Contract.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ContractDTO result = service.create(4L, request(ContractType.PERMANENT, "2024-01-01", null));

        ArgumentCaptor<Contract> captor = ArgumentCaptor.forClass(Contract.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getEmployee()).isSameAs(employee);
        assertThat(result.getEmployeeId()).isEqualTo(4L);
        assertThat(result.getGrossMonthlySalary()).isEqualByComparingTo("3200.00");
    }

    @Test
    void create_shouldAcceptAContractStartingTheDayAfterThePreviousOne() {
        when(employeeService.lockById(4L)).thenReturn(employee);
        when(repository.findByEmployeeIdOrderByStartDateDesc(4L))
                .thenReturn(List.of(contract(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31))));
        when(repository.save(any(Contract.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ContractDTO result = service.create(4L, request(ContractType.PERMANENT, "2025-01-01", null));

        assertThat(result.getStartDate()).isEqualTo(LocalDate.of(2025, 1, 1));
    }

    @Test
    void create_shouldThrow409_whenItOverlapsAnotherContract() {
        when(employeeService.lockById(4L)).thenReturn(employee);
        when(repository.findByEmployeeIdOrderByStartDateDesc(4L))
                .thenReturn(List.of(contract(LocalDate.of(2024, 1, 1), null)));

        assertThatThrownBy(() -> service.create(4L, request(ContractType.FIXED_TERM, "2025-01-01", "2025-06-30")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("The contract overlaps contract 1 (2024-01-01 to open)");
        verify(repository, never()).save(any());
    }

    @Test
    void create_shouldThrow400_whenAFixedTermContractHasNoEndDate() {
        when(employeeService.lockById(4L)).thenReturn(employee);

        assertStatus(() -> service.create(4L, request(ContractType.FIXED_TERM, "2024-01-01", null)),
                HttpStatus.BAD_REQUEST, "A FIXED_TERM contract needs an end date");
    }

    @Test
    void create_shouldThrow400_whenAPermanentContractHasAnEndDate() {
        when(employeeService.lockById(4L)).thenReturn(employee);

        assertStatus(() -> service.create(4L, request(ContractType.PERMANENT, "2024-01-01", "2024-12-31")),
                HttpStatus.BAD_REQUEST, "A PERMANENT contract has no end date when it is signed");
    }

    @Test
    void create_shouldThrow400_whenItEndsBeforeItStarts() {
        when(employeeService.lockById(4L)).thenReturn(employee);

        assertStatus(() -> service.create(4L, request(ContractType.INTERNSHIP, "2024-06-01", "2024-05-31")),
                HttpStatus.BAD_REQUEST, "The contract ends before it starts");
    }

    @Test
    void create_shouldThrow400_whenItStartsBeforeTheHireDate() {
        when(employeeService.lockById(4L)).thenReturn(employee);

        assertStatus(() -> service.create(4L, request(ContractType.PERMANENT, "2023-12-31", null)),
                HttpStatus.BAD_REQUEST, "The contract starts before the hire date (2024-01-01)");
    }

    @Test
    void create_shouldThrow409_whenTheEmployeeHasLeft() {
        employee.setStatus(EmployeeStatus.TERMINATED);
        when(employeeService.lockById(4L)).thenReturn(employee);

        assertStatus(() -> service.create(4L, request(ContractType.PERMANENT, "2024-01-01", null)),
                HttpStatus.CONFLICT, "Employee 4 has left the company");
    }

    @Test
    void create_shouldThrow404_whenTheEmployeeIsUnknown() {
        when(employeeService.lockById(99L)).thenThrow(new ResourceNotFoundException("Employee", 99L));

        assertThatThrownBy(() -> service.create(99L, request(ContractType.PERMANENT, "2024-01-01", null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void findMine_shouldGiveTheContractsOfTheCallersRecord() {
        Contract contract = contract(LocalDate.of(2024, 1, 1), null);
        contract.setEmployee(employee);
        when(employeeService.findOwnRecord("amina@example.com")).thenReturn(employee);
        when(repository.findByEmployeeIdOrderByStartDateDesc(4L)).thenReturn(List.of(contract));

        assertThat(service.findMine("amina@example.com")).extracting(ContractDTO::getEmployeeId).containsExactly(4L);
    }

    @Test
    void end_shouldShortenTheContract() {
        Contract contract = contract(LocalDate.of(2024, 1, 1), null);
        when(repository.findById(1L)).thenReturn(Optional.of(contract));

        ContractDTO result = service.end(1L, LocalDate.of(2025, 3, 31));

        assertThat(result.getEndDate()).isEqualTo(LocalDate.of(2025, 3, 31));
        verify(repository, never()).save(any()); // dirty checking saves it at commit
    }

    @Test
    void findById_shouldThrow404_whenUnknown() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Contract with id 99 not found");
    }

    private void assertStatus(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, HttpStatus status,
                              String message) {
        assertThatThrownBy(call)
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining(message)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(status));
        verify(repository, never()).save(any());
    }

    private ContractRequest request(ContractType type, String start, String end) {
        return ContractRequest.builder()
                .type(type)
                .startDate(LocalDate.parse(start))
                .endDate(end == null ? null : LocalDate.parse(end))
                .grossMonthlySalary(new BigDecimal("3200.00"))
                .weeklyHours(new BigDecimal("35"))
                .build();
    }
}
