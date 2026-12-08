package com.monssef.hrservice.leave;

import com.monssef.hrservice.employee.Employee;

import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;

// Leave entities for the unit tests, without a database
public final class LeaveFixtures {

    private LeaveFixtures() {
    }

    public static LeaveType annual() {
        return leaveType(1L, "ANNUAL", "Congé annuel", 18);
    }

    public static LeaveType sick() {
        return leaveType(2L, "SICK", "Congé maladie", null);
    }

    public static LeaveType leaveType(Long id, String code, String name, Integer annualDays) {
        LeaveType leaveType = new LeaveType();
        leaveType.setId(id);
        leaveType.setCode(code);
        leaveType.setName(name);
        leaveType.setAnnualDays(annualDays);
        return leaveType;
    }

    public static LeaveRequest request(Long id, Employee employee, LeaveType leaveType, LeaveRequestStatus status,
                                       String start, String end, Map<Integer, Integer> days) {
        LeaveRequest request = new LeaveRequest();
        request.setId(id);
        request.setEmployee(employee);
        request.setLeaveType(leaveType);
        request.setStatus(status);
        request.setStartDate(LocalDate.parse(start));
        request.setEndDate(LocalDate.parse(end));
        request.setDays(new TreeMap<>(days));
        return request;
    }

    public static LeaveBalance balance(Employee employee, LeaveType leaveType, int year, int used) {
        LeaveBalance balance = LeaveBalance.open(employee, leaveType, year);
        balance.setUsedDays(used);
        return balance;
    }
}
