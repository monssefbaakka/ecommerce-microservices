package com.monssef.hrservice.leave;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.calendar.WorkingDayCalendar;
import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.leave.dto.LeaveRequestCreate;
import com.monssef.hrservice.leave.dto.LeaveRequestDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import java.util.SortedMap;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LeaveRequestService {

    // What ?sort= may name: the search is a @Query, where Spring Data appends any property as given
    private static final Set<String> SORTABLE = Set.of("startDate", "endDate", "daysCount", "status", "createdAt");

    // A new request may share no day with these
    private static final Set<LeaveRequestStatus> BLOCKING = EnumSet.of(LeaveRequestStatus.PENDING, LeaveRequestStatus.APPROVED);

    private final LeaveRequestRepository repository;
    private final EmployeeService employeeService;
    private final LeaveTypeService leaveTypeService;
    private final LeaveBalanceService balanceService;
    private final WorkingDayCalendar calendar;
    private final LeaveRequestMapper mapper;
    private final LeaveEvents events;
    private final Clock clock;

    /**
     * A request of the caller, for themselves. Its working days are counted with the calendar of the company;
     * it may share no day with another pending or approved request of theirs, and may not take more days than
     * their balance has left. The employee's row stays locked until the commit: two requests sent at once are
     * checked one after the other, like the approvals and cancellations that change the same balance.
     */
    @Transactional
    public LeaveRequestDTO create(String email, LeaveRequestCreate request) {
        Employee employee = employeeService.lockById(employeeService.findOwnRecord(email).getId());
        if (!employee.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You have left the company");
        }
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The leave ends before it starts");
        }
        if (request.getStartDate().isBefore(employee.getHireDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The leave starts before your hire date (%s)".formatted(employee.getHireDate()));
        }
        LeaveType leaveType = leaveTypeService.findEntityById(request.getLeaveTypeId());
        SortedMap<Integer, Integer> days = calendar.workingDaysByYear(request.getStartDate(), request.getEndDate());
        if (days.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No working day between %s and %s: week-end or public holidays only"
                            .formatted(request.getStartDate(), request.getEndDate()));
        }
        repository.findOverlapping(employee.getId(), BLOCKING, request.getStartDate(), request.getEndDate()).stream()
                .findFirst()
                .ifPresent(existing -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "The leave overlaps your %s request %d (%s to %s)".formatted(existing.getStatus(),
                                    existing.getId(), existing.getStartDate(), existing.getEndDate()));
                });
        balanceService.checkAvailable(employee, leaveType, days);

        LeaveRequest leave = new LeaveRequest();
        leave.setEmployee(employee);
        leave.setLeaveType(leaveType);
        leave.setStartDate(request.getStartDate());
        leave.setEndDate(request.getEndDate());
        leave.setDays(days);
        leave.setReason(request.getReason());
        return mapper.toDto(repository.save(leave));
    }

    // The requests of the caller, optionally of one status
    public Page<LeaveRequestDTO> findMine(String email, LeaveRequestStatus status, Pageable pageable) {
        checkSort(pageable);
        Employee employee = employeeService.findOwnRecord(email);
        return repository.search(employee.getId(), null, status, pageable).map(mapper::toDto);
    }

    /**
     * HR_ADMIN searches every request. A MANAGER gets those of the employees they manage directly: the requests
     * waiting for them with ?status=PENDING.
     */
    public Page<LeaveRequestDTO> findAll(CurrentUser viewer, Long employeeId, LeaveRequestStatus status,
                                         Pageable pageable) {
        checkSort(pageable);
        Long managerId = viewer.hrAdmin() ? null : employeeService.findOwnRecord(viewer.email()).getId();
        return repository.search(employeeId, managerId, status, pageable).map(mapper::toDto);
    }

    // The employee, their direct manager and HR_ADMIN read a request; anyone else gets a 404
    public LeaveRequestDTO findById(CurrentUser viewer, Long id) {
        LeaveRequest leave = findEntityById(id);
        if (!isOwner(viewer, leave) && !mayReview(viewer, leave)) {
            throw new ResourceNotFoundException("Leave request", id);
        }
        return mapper.toDto(leave);
    }

    /**
     * The direct manager of the employee, or HR_ADMIN, approves a pending request: its days are taken from the
     * balance of each year it covers (409 if one has not enough left), and leave.approved is written to the
     * outbox in the same transaction.
     */
    @Transactional
    public LeaveRequestDTO approve(CurrentUser viewer, Long id, String comment) {
        LeaveRequest leave = findForDecision(viewer, id);
        leave.approve(viewer.email(), blankToNull(comment), Instant.now(clock));
        balanceService.take(leave.getEmployee(), leave.getLeaveType(), leave.getDaysByYear());
        events.approved(leave);
        return mapper.toDto(leave);
    }

    // The same people reject a pending request, saying why
    @Transactional
    public LeaveRequestDTO reject(CurrentUser viewer, Long id, String comment) {
        if (blankToNull(comment) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rejection needs a comment");
        }
        LeaveRequest leave = findForDecision(viewer, id);
        leave.reject(viewer.email(), comment.trim(), Instant.now(clock));
        return mapper.toDto(leave);
    }

    /**
     * The employee withdraws their request, or HR_ADMIN does it for them: a pending one at any time, an approved
     * one before its first day, whose days go back to the balances.
     */
    @Transactional
    public LeaveRequestDTO cancel(CurrentUser viewer, Long id) {
        LeaveRequest leave = findEntityById(id);
        employeeService.lockById(leave.getEmployee().getId());
        if (!isOwner(viewer, leave) && !viewer.hrAdmin()) {
            if (mayReview(viewer, leave)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Only the employee or HR_ADMIN cancels a leave request");
            }
            throw new ResourceNotFoundException("Leave request", id);
        }
        if (leave.cancel(LocalDate.now(clock))) {
            balanceService.giveBack(leave.getEmployee(), leave.getLeaveType(), leave.getDaysByYear());
        }
        return mapper.toDto(leave);
    }

    /**
     * A request about to change, with its employee's row locked like on a creation. Nobody decides on their own
     * request (403, even HR_ADMIN); someone who may not read it gets a 404.
     */
    private LeaveRequest findForDecision(CurrentUser viewer, Long id) {
        LeaveRequest leave = findEntityById(id);
        employeeService.lockById(leave.getEmployee().getId());
        if (isOwner(viewer, leave)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot review your own leave request");
        }
        if (!mayReview(viewer, leave)) {
            throw new ResourceNotFoundException("Leave request", id);
        }
        return leave;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    private LeaveRequest findEntityById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Leave request", id));
    }

    private static boolean isOwner(CurrentUser viewer, LeaveRequest leave) {
        return leave.getEmployee().getEmail().equalsIgnoreCase(viewer.email());
    }

    // HR_ADMIN, or the direct manager of the employee
    private static boolean mayReview(CurrentUser viewer, LeaveRequest leave) {
        Employee manager = leave.getEmployee().getManager();
        return viewer.hrAdmin() || manager != null && manager.getEmail().equalsIgnoreCase(viewer.email());
    }

    private static void checkSort(Pageable pageable) {
        pageable.getSort().forEach(order -> {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sort property: " + order.getProperty());
            }
        });
    }
}
