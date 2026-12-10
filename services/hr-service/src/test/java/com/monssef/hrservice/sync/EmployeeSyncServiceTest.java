package com.monssef.hrservice.sync;

import com.monssef.hrservice.department.Department;
import com.monssef.hrservice.department.DepartmentRepository;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeRepository;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.employee.EmployeeStatus;
import com.monssef.hrservice.employee.dto.EmployeeDTO;
import com.monssef.hrservice.employee.dto.EmployeeRequest;
import com.monssef.hrservice.position.Position;
import com.monssef.hrservice.position.PositionRepository;
import com.monssef.hrservice.sync.dto.EmployeeSyncRequest;
import com.monssef.hrservice.sync.dto.EmployeeSyncResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Optional;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static com.monssef.hrservice.employee.EmployeeFixtures.position;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeeSyncServiceTest {

    private static final LocalDate HIRED = LocalDate.of(2024, 1, 1);

    @Mock
    private EmployeeRepository employees;

    @Mock
    private EmployeeService employeeService;

    @Mock
    private DepartmentRepository departments;

    @Mock
    private PositionRepository positions;

    @InjectMocks
    private EmployeeSyncService service;

    // position(3L): "Accountant" in department 10, FIN "Finance" (EmployeeFixtures)
    private final Position accountant = position(3L);

    @BeforeEach
    void knownOrganization() {
        lenient().when(departments.findByCode("FIN")).thenReturn(Optional.of(accountant.getDepartment()));
        lenient().when(positions.findByDepartmentIdAndTitleIgnoreCase(10L, "Accountant"))
                .thenReturn(Optional.of(accountant));
    }

    // --- A new employee ---

    @Test
    void upsert_shouldCreateAnUnknownEmployee_throughEmployeeService() {
        when(employees.findByEmployeeNumber("E-42")).thenReturn(Optional.empty());
        when(employeeService.create(any())).thenReturn(EmployeeDTO.builder().id(42L).build());

        EmployeeSyncResult result = service.upsert("E-42", request().build());

        assertThat(result).isEqualTo(new EmployeeSyncResult(42L, "E-42", SyncOutcome.CREATED));
        ArgumentCaptor<EmployeeRequest> created = ArgumentCaptor.forClass(EmployeeRequest.class);
        verify(employeeService).create(created.capture());
        assertThat(created.getValue().getEmployeeNumber()).isEqualTo("E-42");
        assertThat(created.getValue().getEmail()).isEqualTo("amina@example.com");
        assertThat(created.getValue().getHireDate()).isEqualTo(HIRED);
        assertThat(created.getValue().getPositionId()).isEqualTo(3L);
        assertThat(created.getValue().getManagerId()).isNull();
        assertThat(created.getValue().getPhone()).isNull();
        assertThat(created.getValue().getDependents()).isNull(); // 0 through EmployeeMapper
    }

    @Test
    void upsert_shouldSkipAnUnknownEmployee_whoHasAlreadyLeft() {
        when(employees.findByEmployeeNumber("E-42")).thenReturn(Optional.empty());

        EmployeeSyncResult result = service.upsert("E-42", request().terminationDate(LocalDate.of(2025, 6, 30)).build());

        assertThat(result).isEqualTo(new EmployeeSyncResult(null, "E-42", SyncOutcome.SKIPPED));
        verifyNoInteractions(employeeService, departments, positions);
    }

    @Test
    void upsert_shouldLinkTheManager_byTheirNumber() {
        Employee manager = employee(7L, "manager@example.com", null);
        when(employees.findByEmployeeNumber("E-42")).thenReturn(Optional.empty());
        when(employees.findByEmployeeNumber("E-7")).thenReturn(Optional.of(manager));
        when(employeeService.create(any())).thenReturn(EmployeeDTO.builder().id(42L).build());

        service.upsert("E-42", request().managerNumber("E-7").build());

        ArgumentCaptor<EmployeeRequest> created = ArgumentCaptor.forClass(EmployeeRequest.class);
        verify(employeeService).create(created.capture());
        assertThat(created.getValue().getManagerId()).isEqualTo(7L);
    }

    @Test
    void upsert_shouldReturn409_whenTheManagerIsNotKnownYet() {
        when(employees.findByEmployeeNumber("E-42")).thenReturn(Optional.empty());
        when(employees.findByEmployeeNumber("E-7")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.upsert("E-42", request().managerNumber("E-7").build()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Manager E-7 is not known yet")
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(employeeService, never()).create(any());
    }

    // --- The department and the position ---

    @Test
    void upsert_shouldFindTheDepartmentAndPosition_whateverTheCaseOfTheCodeAndTheSpaces() {
        when(employees.findByEmployeeNumber("E-42")).thenReturn(Optional.empty());
        when(employeeService.create(any())).thenReturn(EmployeeDTO.builder().id(42L).build());

        service.upsert("E-42", request().departmentCode(" fin ").positionTitle(" Accountant ").build());

        verify(departments, never()).save(any());
        verify(positions, never()).save(any());
    }

    @Test
    void upsert_shouldCreateAMissingDepartmentAndPosition_withTheNamesOfSap() {
        when(employees.findByEmployeeNumber("E-42")).thenReturn(Optional.empty());
        when(departments.findByCode("SALES")).thenReturn(Optional.empty());
        when(departments.existsByNameIgnoreCase("Ventes")).thenReturn(false);
        when(departments.save(any())).thenAnswer(invocation -> {
            Department department = invocation.getArgument(0);
            department.setId(20L);
            return department;
        });
        when(positions.findByDepartmentIdAndTitleIgnoreCase(20L, "Commercial")).thenReturn(Optional.empty());
        when(positions.save(any())).thenAnswer(invocation -> {
            Position position = invocation.getArgument(0);
            position.setId(30L);
            return position;
        });
        when(employeeService.create(any())).thenReturn(EmployeeDTO.builder().id(42L).build());

        service.upsert("E-42", request().departmentCode("sales").departmentName(" Ventes ")
                .positionTitle("Commercial").build());

        ArgumentCaptor<Department> department = ArgumentCaptor.forClass(Department.class);
        verify(departments).save(department.capture());
        assertThat(department.getValue().getCode()).isEqualTo("SALES");
        assertThat(department.getValue().getName()).isEqualTo("Ventes");
        ArgumentCaptor<Position> position = ArgumentCaptor.forClass(Position.class);
        verify(positions).save(position.capture());
        assertThat(position.getValue().getTitle()).isEqualTo("Commercial");
        assertThat(position.getValue().getDepartment().getId()).isEqualTo(20L);
        ArgumentCaptor<EmployeeRequest> created = ArgumentCaptor.forClass(EmployeeRequest.class);
        verify(employeeService).create(created.capture());
        assertThat(created.getValue().getPositionId()).isEqualTo(30L);
    }

    @Test
    void upsert_shouldReturn409_whenANewDepartmentCodeComesWithTheNameOfAnotherOne() {
        when(employees.findByEmployeeNumber("E-42")).thenReturn(Optional.empty());
        when(departments.findByCode("FIN2")).thenReturn(Optional.empty());
        when(departments.existsByNameIgnoreCase("Finance")).thenReturn(true);

        assertThatThrownBy(() -> service.upsert("E-42", request().departmentCode("FIN2").build()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("another department already has the name Finance");
        verify(departments, never()).save(any());
        verifyNoInteractions(employeeService);
    }

    // --- A known employee ---

    @Test
    void upsert_shouldChangeNothing_whenSapGivesTheSameRecord() {
        Employee amina = known();

        EmployeeSyncResult result = service.upsert("E-42", request().build());

        assertThat(result).isEqualTo(new EmployeeSyncResult(42L, "E-42", SyncOutcome.UNCHANGED));
        verify(employeeService, never()).update(anyLong(), any());
        verify(employeeService, never()).terminate(anyLong(), any());
        assertThat(amina.getEmail()).isEqualTo("amina@example.com");
    }

    @Test
    void upsert_shouldUpdateAChangedRecord_keepingThePhoneAndTheDependents() {
        Employee amina = known();
        amina.setPhone("+212 6 00 00 00 00");
        amina.setDependents(2);

        EmployeeSyncResult result = service.upsert("E-42", request().lastName("Benali-Idrissi").build());

        assertThat(result.outcome()).isEqualTo(SyncOutcome.UPDATED);
        ArgumentCaptor<EmployeeRequest> updated = ArgumentCaptor.forClass(EmployeeRequest.class);
        verify(employeeService).update(eq(42L), updated.capture());
        assertThat(updated.getValue().getLastName()).isEqualTo("Benali-Idrissi");
        assertThat(updated.getValue().getPhone()).isEqualTo("+212 6 00 00 00 00");
        assertThat(updated.getValue().getDependents()).isEqualTo(2);
    }

    @Test
    void upsert_shouldUpdate_whenTheManagerChanges() {
        known();
        when(employees.findByEmployeeNumber("E-7")).thenReturn(Optional.of(employee(7L, "manager@example.com", null)));

        EmployeeSyncResult result = service.upsert("E-42", request().managerNumber("E-7").build());

        assertThat(result.outcome()).isEqualTo(SyncOutcome.UPDATED);
        verify(employeeService).update(eq(42L), any());
    }

    @Test
    void upsert_shouldTerminateAnEmployeeWhoLeftInSap() {
        known();
        LocalDate lastDay = LocalDate.of(2026, 12, 31);

        EmployeeSyncResult result = service.upsert("E-42", request().terminationDate(lastDay).build());

        assertThat(result).isEqualTo(new EmployeeSyncResult(42L, "E-42", SyncOutcome.TERMINATED));
        verify(employeeService, never()).update(anyLong(), any());
        verify(employeeService).terminate(42L, lastDay);
    }

    @Test
    void upsert_shouldApplyTheChangesBeforeTheTermination() {
        known();
        LocalDate lastDay = LocalDate.of(2026, 12, 31);

        EmployeeSyncResult result = service.upsert("E-42", request().firstName("Aminata").terminationDate(lastDay).build());

        assertThat(result.outcome()).isEqualTo(SyncOutcome.TERMINATED);
        var order = org.mockito.Mockito.inOrder(employeeService);
        order.verify(employeeService).update(eq(42L), any());
        order.verify(employeeService).terminate(42L, lastDay);
    }

    @Test
    void upsert_shouldLeaveAnEmployeeWhoLeftOnBothSides_asTheyAre() {
        Employee amina = known();
        amina.terminate(LocalDate.of(2025, 3, 31));

        EmployeeSyncResult result = service.upsert("E-42", request().terminationDate(LocalDate.of(2025, 4, 30)).build());

        assertThat(result.outcome()).isEqualTo(SyncOutcome.UNCHANGED);
        assertThat(amina.getTerminationDate()).isEqualTo(LocalDate.of(2025, 3, 31));
        verifyNoInteractions(employeeService);
    }

    @Test
    void upsert_shouldReturn409_forAnEmployeeWhoLeftHere_butIsActiveInSap() {
        Employee amina = known();
        amina.terminate(LocalDate.of(2025, 3, 31));

        assertThatThrownBy(() -> service.upsert("E-42", request().build()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("a return is not synchronized");
        assertThat(amina.getStatus()).isEqualTo(EmployeeStatus.TERMINATED);
        verifyNoInteractions(employeeService);
    }

    // Amina as hr-service knows her: the same as request()
    private Employee known() {
        Employee amina = employee(42L, "amina@example.com", null);
        amina.setEmployeeNumber("E-42");
        amina.setFirstName("Amina");
        amina.setLastName("Benali");
        amina.setHireDate(HIRED);
        amina.setPosition(accountant);
        when(employees.findByEmployeeNumber("E-42")).thenReturn(Optional.of(amina));
        return amina;
    }

    private static EmployeeSyncRequest.EmployeeSyncRequestBuilder request() {
        return EmployeeSyncRequest.builder()
                .firstName("Amina")
                .lastName("Benali")
                .email("amina@example.com")
                .hireDate(HIRED)
                .departmentCode("FIN")
                .departmentName("Finance")
                .positionTitle("Accountant");
    }
}
