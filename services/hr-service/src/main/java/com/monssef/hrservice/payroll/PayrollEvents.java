package com.monssef.hrservice.payroll;

import com.monssef.hrservice.messaging.Outbox;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * The events of the payroll, read by notification-service (an email to the employee: their payslip is ready).
 * No amount in them: a salary only leaves hr-service through its own API, to HR_ADMIN and the employee.
 * A field is added without breaking a reader, never renamed or removed.
 */
@Component
@RequiredArgsConstructor
public class PayrollEvents {

    public static final String GENERATED = "payroll.generated";

    private final Outbox outbox;

    // In the transaction of the generation: published only if it commits
    public void generated(Payslip payslip) {
        outbox.append(GENERATED, new PayrollGeneratedEvent(
                payslip.getId(),
                payslip.getEmployee().getId(),
                payslip.getEmployee().getEmployeeNumber(),
                payslip.getEmployee().getEmail(),
                payslip.getEmployee().getFirstName(),
                payslip.getYear(),
                payslip.getMonth()));
    }

    public record PayrollGeneratedEvent(Long payslipId, Long employeeId, String employeeNumber, String employeeEmail,
                                        String employeeFirstName, int year, int month) {
    }
}
