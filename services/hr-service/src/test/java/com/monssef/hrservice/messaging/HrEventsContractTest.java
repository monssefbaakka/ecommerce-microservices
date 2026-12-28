package com.monssef.hrservice.messaging;

import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeEvents;
import com.monssef.hrservice.employee.EmployeeFixtures;
import com.monssef.hrservice.leave.LeaveEvents;
import com.monssef.hrservice.leave.LeaveFixtures;
import com.monssef.hrservice.leave.LeaveRequestStatus;
import com.monssef.hrservice.payroll.PayrollEvents;
import com.monssef.hrservice.payroll.Payslip;
import com.monssef.hrservice.support.Contracts;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * This side of the contracts of the events hr-service publishes (contracts/events): each one is written to the
 * outbox under its type, with at least the fields its readers rely on.
 */
@ExtendWith(MockitoExtension.class)
class HrEventsContractTest {

    @Mock
    private Outbox outbox;

    static List<Contracts.Event> contracts() {
        return Contracts.publishedBy("hr-service");
    }

    @ParameterizedTest
    @MethodSource("contracts")
    void event_shouldHaveTheFieldsOfTheContract(Contracts.Event contract) throws Exception {
        Employee amina = amina();
        switch (contract.type()) {
            case "employee.created" -> new EmployeeEvents(outbox).created(amina);
            case "employee.terminated" -> {
                amina.terminate(LocalDate.of(2030, 6, 30));
                new EmployeeEvents(outbox).terminated(amina);
            }
            case "leave.approved" -> new LeaveEvents(outbox).approved(LeaveFixtures.request(3L, amina,
                    LeaveFixtures.annual(), LeaveRequestStatus.APPROVED, "2030-02-04", "2030-02-08", Map.of(2030, 5)));
            case "payroll.generated" -> {
                Payslip payslip = new Payslip();
                payslip.setId(9L);
                payslip.setEmployee(amina);
                payslip.setYear(2026);
                payslip.setMonth(12);
                new PayrollEvents(outbox).generated(payslip);
            }
            default -> throw new AssertionError("No test for the contract " + contract);
        }

        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        verify(outbox).append(eq(contract.type()), published.capture());
        Contracts.assertIncludes(contract.payload().toString(), published.getValue());
    }

    private static Employee amina() {
        Employee amina = EmployeeFixtures.employee(2L, "amina@example.com",
                EmployeeFixtures.employee(1L, "manager@example.com", null));
        amina.setFirstName("Amina");
        amina.setLastName("Benali");
        amina.setHireDate(LocalDate.of(2026, 12, 1));
        amina.getPosition().setTitle("Comptable");
        return amina;
    }
}
