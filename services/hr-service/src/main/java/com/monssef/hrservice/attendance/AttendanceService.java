package com.monssef.hrservice.attendance;

import com.monssef.hrservice.attendance.dto.AttendanceDayDTO;
import com.monssef.hrservice.calendar.WorkingDayCalendar;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.leave.LeaveRequestRepository;
import com.monssef.hrservice.leave.LeaveRequestStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;

/**
 * The check-in and check-out of the employees, on the day of the company's clock (Casablanca). The employee's row
 * stays locked until the commit, like on a leave request: two check-ins sent at once are checked one after the
 * other.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AttendanceService {

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");

    private final AttendanceRepository repository;
    private final EmployeeService employeeService;
    private final LeaveRequestRepository leaveRequestRepository;
    private final WorkingDayCalendar calendar;
    private final AttendanceRules rules;
    private final AttendanceMapper mapper;
    private final Clock clock;

    /**
     * The caller arrives: once a day, never on a day of an approved leave of theirs. A check-in on a working day
     * past the start and its tolerance is LATE; a day off is never late.
     */
    @Transactional
    public AttendanceDayDTO checkIn(String email) {
        Employee employee = lockOwnRecord(email);
        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        if (today.isBefore(employee.getHireDate())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You only join the company on %s".formatted(employee.getHireDate()));
        }
        repository.findByEmployeeIdAndWorkDate(employee.getId(), today).ifPresent(existing -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You already checked in today at %s".formatted(hour(existing.getCheckIn())));
        });
        if (isOnLeave(employee, today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You are on leave today");
        }
        int late = rules.lateMinutes(LocalTime.ofInstant(now, clock.getZone()), calendar.isWorkingDay(today));
        Attendance attendance = Attendance.checkIn(employee, today, now, late, rules.statusOf(late));
        return mapper.toDto(repository.save(attendance));
    }

    /**
     * The caller leaves: closes today's check-in with the time worked and the overtime. A day started before
     * midnight has to be closed the same day.
     */
    @Transactional
    public AttendanceDayDTO checkOut(String email) {
        Employee employee = lockOwnRecord(email);
        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        Attendance attendance = repository.findByEmployeeIdAndWorkDate(employee.getId(), today)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "You have not checked in today"));
        if (attendance.isCheckedOut()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You already checked out today at %s".formatted(hour(attendance.getCheckOut())));
        }
        int worked = rules.workedMinutes(attendance.getCheckIn(), now);
        attendance.checkOut(now, worked, rules.overtimeMinutes(worked, calendar.isWorkingDay(today)));
        return mapper.toDto(attendance); // saved by dirty checking
    }

    private Employee lockOwnRecord(String email) {
        Employee employee = employeeService.lockById(employeeService.findOwnRecord(email).getId());
        if (!employee.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You have left the company");
        }
        return employee;
    }

    private boolean isOnLeave(Employee employee, LocalDate day) {
        return !leaveRequestRepository.findOverlapping(employee.getId(), Set.of(LeaveRequestStatus.APPROVED), day, day)
                .isEmpty();
    }

    private String hour(Instant instant) {
        return HOUR.format(LocalTime.ofInstant(instant, clock.getZone()));
    }
}
