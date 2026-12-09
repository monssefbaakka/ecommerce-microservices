package com.monssef.hrservice.payroll;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.config.SchedulingConfig;
import com.monssef.hrservice.contract.Contract;
import com.monssef.hrservice.contract.ContractRepository;
import com.monssef.hrservice.contract.ContractType;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.payroll.dto.PayslipDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PayrollServiceTest {

    @Mock
    private PayslipRepository repository;

    @Mock
    private EmployeeService employeeService;

    @Mock
    private ContractRepository contractRepository;

    @Mock
    private PayrollEvents events;

    private PayrollService service;

    // Hired on 2024-01-01 (EmployeeFixtures)
    private final Employee amina = employee(4L, "amina@example.com", null);

    private final CurrentUser asAmina = new CurrentUser("amina@example.com", false);
    private final CurrentUser asOther = new CurrentUser("other@example.com", false);
    private final CurrentUser asHr = new CurrentUser("hr@example.com", true);

    @BeforeEach
    void setUp() {
        // Wednesday 9 December 2026 in Casablanca
        Clock clock = Clock.fixed(LocalDateTime.parse("2026-12-09T12:00:00").atZone(SchedulingConfig.ZONE).toInstant(),
                SchedulingConfig.ZONE);
        service = new PayrollService(repository, employeeService, contractRepository,
                new PayrollCalculator(PayrollCalculatorTest.RATES), Mappers.getMapper(PayslipMapper.class),
                new PayslipPdf(), events, clock);
    }

    // --- generate ---

    @Test
    void generate_shouldCalculateFromTheContractOfTheMonthAndTheDependents() {
        amina.setDependents(2);
        givenAmina();
        when(contractRepository.findByEmployeeIdOrderByStartDateDesc(4L)).thenReturn(List.of(
                contract(8L, "2027-01-01", null, "12000"),          // starts after the month
                contract(7L, "2026-01-01", "2026-12-31", "10000"),  // the one of December
                contract(6L, "2024-01-01", "2025-12-31", "8000")));
        when(repository.save(any(Payslip.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PayslipDTO result = service.generate("hr@example.com", 4L, 2026, 12);

        assertThat(result.getContractId()).isEqualTo(7L);
        assertThat(result.getContractType()).isEqualTo(ContractType.FIXED_TERM);
        assertThat(result.getDependents()).isEqualTo(2);
        assertThat(result.getGrossSalary()).isEqualByComparingTo("10000.00");
        assertThat(result.getNetSalary()).isEqualByComparingTo("8986.97"); // PayrollCalculatorTest
        assertThat(result.getEmployerCost()).isEqualByComparingTo("11749.80");
        assertThat(result.getGeneratedBy()).isEqualTo("hr@example.com");
        assertThat(result.getEmployeeName()).isEqualTo("First4 Last4");
        ArgumentCaptor<Payslip> saved = ArgumentCaptor.forClass(Payslip.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getPeriod()).isEqualTo(YearMonth.of(2026, 12));
        verify(events).generated(saved.getValue());
    }

    @Test
    void generate_shouldTakeTheLatestContract_whenTwoShareTheMonth() {
        givenAmina();
        when(contractRepository.findByEmployeeIdOrderByStartDateDesc(4L)).thenReturn(List.of(
                contract(7L, "2026-11-16", null, "9000"),
                contract(6L, "2025-01-01", "2026-11-15", "8000")));
        when(repository.save(any(Payslip.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(service.generate("hr@example.com", 4L, 2026, 11).getContractId()).isEqualTo(7L);
    }

    @Test
    void generate_shouldThrow409_whenTheMonthIsAlreadyGenerated() {
        when(employeeService.lockById(4L)).thenReturn(amina);
        when(repository.existsByEmployeeIdAndYearAndMonth(4L, 2026, 11)).thenReturn(true);

        assertStatus(() -> service.generate("hr@example.com", 4L, 2026, 11),
                HttpStatus.CONFLICT, "The payslip of 2026-11 is already generated for employee 4");
        verify(repository, never()).save(any());
        verifyNoInteractions(events);
    }

    @Test
    void generate_shouldThrow409_withoutAContractThatMonth() {
        givenAmina();
        when(contractRepository.findByEmployeeIdOrderByStartDateDesc(4L))
                .thenReturn(List.of(contract(6L, "2024-01-01", "2026-10-31", "8000")));

        assertStatus(() -> service.generate("hr@example.com", 4L, 2026, 11),
                HttpStatus.CONFLICT, "Employee 4 has no contract in 2026-11");
        verify(repository, never()).save(any());
    }

    @Test
    void generate_shouldAcceptTheCurrentMonth_butNotTheNext() {
        assertStatus(() -> service.generate("hr@example.com", 4L, 2027, 1),
                HttpStatus.BAD_REQUEST, "The payslip of 2027-01 cannot be generated before that month");
        verifyNoInteractions(employeeService);
    }

    @Test
    void generate_shouldThrow400_onAMonthOrYearOutOfRange() {
        assertStatus(() -> service.generate("hr@example.com", 4L, 2026, 13),
                HttpStatus.BAD_REQUEST, "The month goes from 1 to 12: 13");
        assertStatus(() -> service.generate("hr@example.com", 4L, 2026, 0),
                HttpStatus.BAD_REQUEST, "The month goes from 1 to 12: 0");
        assertStatus(() -> service.generate("hr@example.com", 4L, 1999, 12),
                HttpStatus.BAD_REQUEST, "Invalid year: 1999");
    }

    // --- read ---

    @Test
    void findOne_shouldBeReadByTheEmployeeAndHrAdmin() {
        when(employeeService.findEntityById(4L)).thenReturn(amina);
        when(repository.findByEmployeeIdAndYearAndMonth(4L, 2026, 11)).thenReturn(Optional.of(payslip()));

        assertThat(service.findOne(asAmina, 4L, 2026, 11).getMonth()).isEqualTo(11);
        assertThat(service.findOne(new CurrentUser("AMINA@example.com", false), 4L, 2026, 11)).isNotNull();
        assertThat(service.findOne(asHr, 4L, 2026, 11)).isNotNull();
    }

    @Test
    void findOne_shouldThrow404_forAnyoneElse_evenTheirManager() {
        when(employeeService.findEntityById(4L)).thenReturn(amina);

        assertThatThrownBy(() -> service.findOne(asOther, 4L, 2026, 11))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(repository, never()).findByEmployeeIdAndYearAndMonth(any(), any(Integer.class), any(Integer.class));
    }

    @Test
    void findOne_shouldThrow404_whenTheMonthHasNoPayslip() {
        when(employeeService.findEntityById(4L)).thenReturn(amina);
        when(repository.findByEmployeeIdAndYearAndMonth(4L, 2026, 10)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findOne(asHr, 4L, 2026, 10))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("No payslip of 2026-10 for employee 4");
    }

    @Test
    void findMine_shouldListTheCallersPayslips() {
        when(employeeService.findOwnRecord("amina@example.com")).thenReturn(amina);
        when(employeeService.findEntityById(4L)).thenReturn(amina);
        when(repository.findByEmployeeIdOrderByYearDescMonthDesc(4L)).thenReturn(List.of(payslip()));

        assertThat(service.findMine("amina@example.com")).extracting(PayslipDTO::getMonth).containsExactly(11);
    }

    // --- helpers ---

    private void givenAmina() {
        when(employeeService.lockById(4L)).thenReturn(amina);
    }

    private Contract contract(Long id, String start, String end, String gross) {
        Contract contract = new Contract();
        contract.setId(id);
        contract.setEmployee(amina);
        contract.setType(end == null ? ContractType.PERMANENT : ContractType.FIXED_TERM);
        contract.setStartDate(LocalDate.parse(start));
        contract.setEndDate(end == null ? null : LocalDate.parse(end));
        contract.setGrossMonthlySalary(new BigDecimal(gross));
        contract.setWeeklyHours(new BigDecimal("44"));
        return contract;
    }

    private Payslip payslip() {
        PayrollResult amounts = new PayrollCalculator(PayrollCalculatorTest.RATES)
                .calculate(new BigDecimal("10000"), 0);
        return Payslip.of(amina, contract(7L, "2026-01-01", null, "10000"), YearMonth.of(2026, 11), amounts,
                "hr@example.com");
    }

    private static void assertStatus(Executable call, HttpStatus status, String reason) {
        assertThatThrownBy(call::execute)
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(status);
                    assertThat(e.getReason()).isEqualTo(reason);
                });
    }
}
