package com.monssef.hrsyncservice.sync;

import com.monssef.hrsyncservice.hr.EmployeeSyncRequest;
import com.monssef.hrsyncservice.sync.EmployeeMapper.MappedEmployee;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ManagersFirstTest {

    @Test
    void order_shouldSendEachManagerBeforeTheirReports_levelByLevel() {
        List<MappedEmployee> fromSap = List.of(
                employee("E004", "E002"),   // reports to E002, who reports to E001
                employee("E002", "E001"),
                employee("E003", "E001"),
                employee("E001", null));    // the top of the organization, last in SAP

        assertThat(numbers(ManagersFirst.order(fromSap))).containsExactly("E001", "E002", "E003", "E004");
    }

    @Test
    void order_shouldSendFirst_anEmployeeWhoseManagerIsNotInTheImport() {
        // E009 is already in hr-service, or failed in SAP: E005 does not wait for them
        List<MappedEmployee> fromSap = List.of(employee("E006", "E005"), employee("E005", "E009"));

        assertThat(numbers(ManagersFirst.order(fromSap))).containsExactly("E005", "E006");
    }

    @Test
    void order_shouldKeepTheOrderOfSap_forEmployeesOfTheSameLevel() {
        List<MappedEmployee> fromSap = List.of(employee("E003", null), employee("E001", null), employee("E002", null));

        assertThat(numbers(ManagersFirst.order(fromSap))).containsExactly("E003", "E001", "E002");
    }

    @Test
    void order_shouldPutALoopOfManagersLast_withoutLosingAnyone() {
        List<MappedEmployee> fromSap = List.of(
                employee("E007", "E008"), employee("E008", "E007"),  // each the manager of the other
                employee("E001", null));

        assertThat(numbers(ManagersFirst.order(fromSap))).containsExactly("E001", "E007", "E008");
    }

    @Test
    void order_shouldKeepEveryEmployment_whenSapGivesTheSameNumberTwice() {
        // A rehire: two employments of the same user, both sent, hr-service keeps the last one
        List<MappedEmployee> fromSap = List.of(employee("E001", null), employee("E002", "E001"), employee("E002", "E001"));

        assertThat(numbers(ManagersFirst.order(fromSap))).containsExactly("E001", "E002", "E002");
    }

    private static List<String> numbers(List<MappedEmployee> employees) {
        return employees.stream().map(MappedEmployee::employeeNumber).toList();
    }

    private static MappedEmployee employee(String number, String manager) {
        return new MappedEmployee(number, new EmployeeSyncRequest("First", "Last", number + "@example.com",
                LocalDate.of(2024, 1, 1), "FIN", "Finance", "Comptable", manager, null));
    }
}
