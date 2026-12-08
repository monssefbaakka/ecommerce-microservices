package com.monssef.hrservice.leave;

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
}
