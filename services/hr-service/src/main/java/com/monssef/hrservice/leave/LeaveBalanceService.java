package com.monssef.hrservice.leave;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import com.monssef.hrservice.leave.dto.LeaveBalanceDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The yearly balances of the types that have an allowance. A balance row is only written by the first approval
 * of a year: until then the employee has the full allowance of the type, and reading it writes nothing.
 * Every change runs with the employee's row locked by LeaveRequestService.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LeaveBalanceService {

    private final LeaveBalanceRepository repository;
    private final LeaveRequestRepository requestRepository;
    private final LeaveTypeService leaveTypeService;
    private final EmployeeService employeeService;
    private final Clock clock;

    // The balances of the caller, for the given year or the current one
    public List<LeaveBalanceDTO> findMine(String email, Integer year) {
        return balances(employeeService.findOwnRecord(email), year);
    }

    // HR_ADMIN reads anyone's balances, a MANAGER those of their direct reports (404 for the others)
    public List<LeaveBalanceDTO> findByEmployee(CurrentUser viewer, Long employeeId, Integer year) {
        return balances(employeeService.findVisibleEntity(viewer, employeeId), year);
    }

    /**
     * Refuses a new request taking more days than the employee still has in one of its years: their allowance,
     * minus what approved requests took, minus what pending ones would take.
     */
    public void checkAvailable(Employee employee, LeaveType leaveType, Map<Integer, Integer> daysByYear) {
        if (!leaveType.hasBalance()) {
            return;
        }
        daysByYear.forEach((year, days) -> {
            int available = remaining(employee, leaveType, year)
                    - requestRepository.sumPendingDays(employee.getId(), leaveType.getId(), year);
            if (days > available) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        LeaveBalance.insufficient(year, Math.max(0, available), days));
            }
        });
    }

    // An approval takes the days of each year from its balance, opened on the way
    @Transactional
    public void take(Employee employee, LeaveType leaveType, Map<Integer, Integer> daysByYear) {
        if (!leaveType.hasBalance()) {
            return;
        }
        daysByYear.forEach((year, days) -> repository
                .findByEmployeeIdAndLeaveTypeIdAndYear(employee.getId(), leaveType.getId(), year)
                .orElseGet(() -> repository.save(LeaveBalance.open(employee, leaveType, year)))
                .take(days)); // saved by dirty checking
    }

    // A cancelled approval gives the days back to the balances it took them from
    @Transactional
    public void giveBack(Employee employee, LeaveType leaveType, Map<Integer, Integer> daysByYear) {
        if (!leaveType.hasBalance()) {
            return;
        }
        daysByYear.forEach((year, days) -> repository
                .findByEmployeeIdAndLeaveTypeIdAndYear(employee.getId(), leaveType.getId(), year)
                .ifPresent(balance -> balance.giveBack(days)));
    }

    private List<LeaveBalanceDTO> balances(Employee employee, Integer year) {
        int forYear = year != null ? year : LocalDate.now(clock).getYear();
        Map<Long, LeaveBalance> opened = repository.findByEmployeeIdAndYear(employee.getId(), forYear).stream()
                .collect(Collectors.toMap(balance -> balance.getLeaveType().getId(), b -> b));
        return leaveTypeService.findAllEntities().stream()
                .filter(LeaveType::hasBalance)
                .map(type -> {
                    LeaveBalance balance = opened.get(type.getId());
                    int total = balance != null ? balance.getTotalDays() : type.getAnnualDays();
                    int used = balance != null ? balance.getUsedDays() : 0;
                    int pending = requestRepository.sumPendingDays(employee.getId(), type.getId(), forYear);
                    return new LeaveBalanceDTO(type.getId(), type.getCode(), type.getName(), forYear, total, used,
                            pending, Math.max(0, total - used - pending));
                })
                .toList();
    }

    private int remaining(Employee employee, LeaveType leaveType, int year) {
        return repository.findByEmployeeIdAndLeaveTypeIdAndYear(employee.getId(), leaveType.getId(), year)
                .map(LeaveBalance::getRemainingDays)
                .orElse(leaveType.getAnnualDays());
    }
}
