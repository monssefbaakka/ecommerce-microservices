package com.monssef.hrservice.attendance;

import com.monssef.hrservice.attendance.dto.AttendanceDayDTO;
import com.monssef.hrservice.attendance.dto.AttendanceSummaryDTO;
import com.monssef.hrservice.attendance.dto.AvailabilityDTO;
import com.monssef.hrservice.auth.CurrentUser;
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
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The check-in and check-out of the employees, on the day of the company's clock (Casablanca), and the days they
 * make. The employee's row stays locked during a check-in or check-out, like on a leave request: two check-ins
 * sent at once are checked one after the other.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AttendanceService {

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");

    // The longest history read at once
    private static final int MAX_DAYS = 366;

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

    // The days of the caller from `from` to `to`, both included: from the 1st of the month to today by default
    public List<AttendanceDayDTO> findMine(String email, LocalDate from, LocalDate to) {
        return history(employeeService.findOwnRecord(email), from, to);
    }

    // HR_ADMIN reads anyone's days, a MANAGER their own and those of their direct reports (404 for the others)
    public List<AttendanceDayDTO> findByEmployee(CurrentUser viewer, Long employeeId, LocalDate from, LocalDate to) {
        return history(employeeService.findVisibleEntity(viewer, employeeId), from, to);
    }

    private List<AttendanceDayDTO> history(Employee employee, LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start = from != null ? from : today.withDayOfMonth(1);
        LocalDate end = to != null ? to : today;
        if (end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "to (%s) is before from (%s)".formatted(end, start));
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At most %d days at a time".formatted(MAX_DAYS));
        }
        return days(employee, start, end, today);
    }

    // The month of the caller, the current one by default
    public AttendanceSummaryDTO summarizeMine(String email, YearMonth month) {
        return summarize(employeeService.findOwnRecord(email), month);
    }

    // The same people as for the history read the month of an employee
    public AttendanceSummaryDTO summarizeByEmployee(CurrentUser viewer, Long employeeId, YearMonth month) {
        return summarize(employeeService.findVisibleEntity(viewer, employeeId), month);
    }

    /**
     * The days of the month up to today, added up. Only the days checked out count in the time worked: a day left
     * open shows in missingCheckOuts instead, once it is over.
     */
    private AttendanceSummaryDTO summarize(Employee employee, YearMonth month) {
        LocalDate today = LocalDate.now(clock);
        YearMonth forMonth = month != null ? month : YearMonth.from(today);
        LocalDate first = latest(forMonth.atDay(1), employee.getHireDate());
        LocalDate last = forMonth.atEndOfMonth();
        if (employee.getTerminationDate() != null) {
            last = earliest(last, employee.getTerminationDate());
        }
        AttendanceSummaryDTO summary = AttendanceSummaryDTO.builder()
                .employeeId(employee.getId())
                .employeeName(employee.getFullName())
                .month(forMonth.toString())
                .workingDays(last.isBefore(first) ? 0 : calendar.workingDays(first, last))
                .build();
        for (AttendanceDayDTO day : days(employee, forMonth.atDay(1), forMonth.atEndOfMonth(), today)) {
            switch (day.getStatus()) {
                case ABSENT -> summary.setAbsentDays(summary.getAbsentDays() + 1);
                case ON_LEAVE -> summary.setLeaveDays(summary.getLeaveDays() + 1);
                case PRESENT, LATE -> {
                    summary.setPresentDays(summary.getPresentDays() + 1);
                    if (day.getStatus() == AttendanceStatus.LATE) {
                        summary.setLateDays(summary.getLateDays() + 1);
                        summary.setLateMinutes(summary.getLateMinutes() + day.getLateMinutes());
                    }
                    if (day.getWorkedMinutes() != null) {
                        summary.setWorkedMinutes(summary.getWorkedMinutes() + day.getWorkedMinutes());
                        summary.setOvertimeMinutes(summary.getOvertimeMinutes() + day.getOvertimeMinutes());
                    } else if (day.getDate().isBefore(today)) {
                        summary.setMissingCheckOuts(summary.getMissingCheckOuts() + 1);
                    }
                }
            }
        }
        return summary;
    }

    /**
     * The days of an employee from start to end, both included, while they work for the company and up to today:
     * <ul>
     *     <li>a day they checked in is PRESENT or LATE, even a day off or a day of leave (they were there);</li>
     *     <li>a working day of an approved leave is ON_LEAVE;</li>
     *     <li>a past working day without a check-in is ABSENT. Today is not, until it is over.</li>
     * </ul>
     * Any other day (week-end, holiday, today before a check-in) is left out.
     */
    private List<AttendanceDayDTO> days(Employee employee, LocalDate start, LocalDate end, LocalDate today) {
        LocalDate first = latest(start, employee.getHireDate());
        LocalDate last = earliest(end, today);
        if (employee.getTerminationDate() != null) {
            last = earliest(last, employee.getTerminationDate());
        }
        if (last.isBefore(first)) {
            return List.of();
        }
        Map<LocalDate, Attendance> checkedIn = repository
                .findByEmployeeIdAndWorkDateBetweenOrderByWorkDate(employee.getId(), first, last).stream()
                .collect(Collectors.toMap(Attendance::getWorkDate, Function.identity()));
        Set<LocalDate> onLeave = leaveDays(employee, first, last);

        List<AttendanceDayDTO> days = new ArrayList<>();
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            Attendance attendance = checkedIn.get(day);
            if (attendance != null) {
                days.add(mapper.toDto(attendance));
            } else if (calendar.isWorkingDay(day) && onLeave.contains(day)) {
                days.add(AttendanceDayDTO.builder().date(day).status(AttendanceStatus.ON_LEAVE).build());
            } else if (calendar.isWorkingDay(day) && day.isBefore(today)) {
                days.add(AttendanceDayDTO.builder().date(day).status(AttendanceStatus.ABSENT).build());
            }
        }
        return days;
    }

    /**
     * Whether an employee is available on a day, today by default: they checked in that day, and for today have
     * not checked out. A check-in wins over a leave, like in the history: they were there. Only known up to today.
     * The same people as for the history ask.
     */
    public AvailabilityDTO availability(CurrentUser viewer, Long employeeId, LocalDate date) {
        Employee employee = employeeService.findVisibleEntity(viewer, employeeId);
        LocalDate today = LocalDate.now(clock);
        LocalDate day = date != null ? date : today;
        if (day.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Presence is only known up to today (%s)".formatted(today));
        }
        AvailabilityReason reason = availabilityReason(employee, day, today);
        return new AvailabilityDTO(employee.getId(), day, reason == AvailabilityReason.PRESENT, reason);
    }

    private AvailabilityReason availabilityReason(Employee employee, LocalDate day, LocalDate today) {
        if (day.isBefore(employee.getHireDate())
                || employee.getTerminationDate() != null && day.isAfter(employee.getTerminationDate())) {
            return AvailabilityReason.NOT_EMPLOYED;
        }
        Attendance attendance = repository.findByEmployeeIdAndWorkDate(employee.getId(), day).orElse(null);
        if (attendance != null) {
            return day.equals(today) && attendance.isCheckedOut()
                    ? AvailabilityReason.CHECKED_OUT : AvailabilityReason.PRESENT;
        }
        if (isOnLeave(employee, day)) {
            return AvailabilityReason.ON_LEAVE;
        }
        if (day.equals(today)) {
            return AvailabilityReason.NOT_CHECKED_IN;
        }
        return calendar.isWorkingDay(day) ? AvailabilityReason.ABSENT : AvailabilityReason.DAY_OFF;
    }

    // The days from first to last covered by an approved leave of the employee
    private Set<LocalDate> leaveDays(Employee employee, LocalDate first, LocalDate last) {
        Set<LocalDate> days = new HashSet<>();
        leaveRequestRepository.findOverlapping(employee.getId(), Set.of(LeaveRequestStatus.APPROVED), first, last)
                .forEach(leave -> latest(leave.getStartDate(), first)
                        .datesUntil(earliest(leave.getEndDate(), last).plusDays(1))
                        .forEach(days::add));
        return days;
    }

    private static LocalDate latest(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate earliest(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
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
