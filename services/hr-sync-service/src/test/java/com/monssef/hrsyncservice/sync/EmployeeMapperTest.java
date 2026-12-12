package com.monssef.hrsyncservice.sync;

import com.monssef.hrsyncservice.hr.EmployeeSyncRequest;
import com.monssef.hrsyncservice.sap.SapEmployee;
import com.monssef.hrsyncservice.sap.SapReferenceData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EmployeeMapperTest {

    private static final LocalDate HIRED = LocalDate.of(2024, 3, 1);

    @Mock
    private SapReferenceData reference;

    @InjectMocks
    private EmployeeMapper mapper;

    @BeforeEach
    void setUp() {
        when(reference.departmentName("FIN")).thenReturn("Finance");
        when(reference.jobTitle("ACC")).thenReturn("Comptable");
    }

    @Test
    void map_shouldGiveTheNamesBehindTheCodes_andTheUserIdAsNumber() {
        EmployeeMapper.MappedEmployee mapped = mapper.map(salma("E001", null));

        assertThat(mapped.employeeNumber()).isEqualTo("E002");
        assertThat(mapped.request()).isEqualTo(new EmployeeSyncRequest("Salma", "Idrissi", "salma.idrissi@example.com",
                HIRED, "FIN", "Finance", "Comptable", "E001", null));
    }

    @Test
    void map_shouldPassOnTheEndOfTheEmployment_asTheTerminationDate() {
        LocalDate lastDay = LocalDate.of(2026, 12, 31);

        assertThat(mapper.map(salma("E001", lastDay)).request().terminationDate()).isEqualTo(lastDay);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NO_MANAGER", "no_manager"})
    void map_shouldGiveNoManager_atTheTopOfTheOrganization(String managerId) {
        assertThat(mapper.map(salma(managerId, null)).request().managerNumber()).isNull();
    }

    @Test
    void map_shouldGiveNoManager_whenSapHasNone() {
        assertThat(mapper.map(salma(null, null)).request().managerNumber()).isNull();
    }

    @Test
    void map_shouldRefuseAnEmploymentWithoutUserId() {
        SapEmployee employee = new SapEmployee(null, "Salma", "Idrissi", "s@example.com", HIRED, null, "FIN", "ACC", null);

        assertThatThrownBy(() -> mapper.map(employee))
                .isInstanceOf(InvalidEmployeeException.class)
                .hasMessage("An employment of SAP has no userId");
    }

    @ParameterizedTest
    @ValueSource(strings = {"E 002", "E002@corp", "E0020000000000000000000"})
    void map_shouldRefuseAUserIdThatIsNotAnEmployeeNumber(String userId) {
        SapEmployee employee = new SapEmployee(userId, "Salma", "Idrissi", "s@example.com", HIRED, null, "FIN", "ACC", null);

        assertThatThrownBy(() -> mapper.map(employee))
                .isInstanceOf(InvalidEmployeeException.class)
                .hasMessageContaining("is not an employee number of hr-service");
    }

    @Test
    void map_shouldNameTheMissingField_andWhereItComesFromInSap() {
        assertMissing(new SapEmployee("E002", null, "Idrissi", "s@example.com", HIRED, null, "FIN", "ACC", null),
                "Employee E002 has no first name (PerPersonal.firstName) in SAP");
        assertMissing(new SapEmployee("E002", "Salma", null, "s@example.com", HIRED, null, "FIN", "ACC", null),
                "Employee E002 has no last name (PerPersonal.lastName) in SAP");
        assertMissing(new SapEmployee("E002", "Salma", "Idrissi", null, HIRED, null, "FIN", "ACC", null),
                "Employee E002 has no email (User.email) in SAP");
        assertMissing(new SapEmployee("E002", "Salma", "Idrissi", "s@example.com", null, null, "FIN", "ACC", null),
                "Employee E002 has no hire date (EmpEmployment.startDate) in SAP");
        assertMissing(new SapEmployee("E002", "Salma", "Idrissi", "s@example.com", HIRED, null, null, "ACC", null),
                "Employee E002 has no department (EmpJob.department) in SAP");
        assertMissing(new SapEmployee("E002", "Salma", "Idrissi", "s@example.com", HIRED, null, "FIN", null, null),
                "Employee E002 has no job code (EmpJob.jobCode) in SAP");
    }

    @Test
    void map_shouldRefuseADepartmentOrAJobCodeSapDoesNotKnow() {
        assertMissing(new SapEmployee("E002", "Salma", "Idrissi", "s@example.com", HIRED, null, "OPS", "ACC", null),
                "Employee E002: department OPS is unknown in SAP");
        assertMissing(new SapEmployee("E002", "Salma", "Idrissi", "s@example.com", HIRED, null, "FIN", "DEV", null),
                "Employee E002: job code DEV is unknown in SAP");
    }

    private void assertMissing(SapEmployee employee, String message) {
        assertThatThrownBy(() -> mapper.map(employee)).isInstanceOf(InvalidEmployeeException.class).hasMessage(message);
    }

    private static SapEmployee salma(String managerId, LocalDate endDate) {
        return new SapEmployee("E002", "Salma", "Idrissi", "salma.idrissi@example.com", HIRED, endDate, "FIN", "ACC",
                managerId);
    }
}
