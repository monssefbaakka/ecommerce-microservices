package com.monssef.hrservice.attendance;

/**
 * Why an employee is available on a day, or not. Only PRESENT is available: checked in that day, and still there
 * if the day is today.
 */
public enum AvailabilityReason {
    PRESENT,
    CHECKED_OUT,        // today: arrived, then left
    NOT_CHECKED_IN,     // today: not arrived (yet)
    ON_LEAVE,
    ABSENT,             // a past working day without a check-in
    DAY_OFF,            // a past week-end day or holiday without a check-in
    NOT_EMPLOYED        // before their hire date or after they left
}
