package com.monssef.hrservice.attendance;

/**
 * What an employee's day was. PRESENT and LATE come from a check-in and are stored; ABSENT (a past working day
 * without one) and ON_LEAVE (a working day of an approved leave) are worked out when the days are read.
 */
public enum AttendanceStatus {
    PRESENT,
    LATE,
    ABSENT,
    ON_LEAVE
}
