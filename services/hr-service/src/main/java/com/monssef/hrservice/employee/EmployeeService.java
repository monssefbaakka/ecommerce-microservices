package com.monssef.hrservice.employee;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.contract.Contract;
import com.monssef.hrservice.contract.ContractRepository;
import com.monssef.hrservice.employee.dto.EmployeeDTO;
import com.monssef.hrservice.employee.dto.EmployeeRequest;
import com.monssef.hrservice.onboarding.Checklists;
import com.monssef.hrservice.position.PositionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EmployeeService {

    // What ?sort= may name. The search is a @Query, where Spring Data appends any property as given: an unknown one
    // would only fail in Hibernate (500), a nested one (manager.email) would sort on data the caller may not see
    private static final Set<String> SORTABLE = Set.of(
            "employeeNumber", "firstName", "lastName", "email", "hireDate", "status", "terminationDate", "createdAt");

    private final EmployeeRepository repository;
    private final PositionService positionService;
    private final ContractRepository contractRepository;
    private final EmployeeMapper mapper;
    private final Checklists checklists;
    private final EmployeeEvents events;

    /**
     * HR_ADMIN searches every employee. A MANAGER only gets the ones they manage directly: the filter on the
     * manager is theirs, whatever the request asks.
     */
    public Page<EmployeeDTO> findAll(CurrentUser viewer, Long departmentId, EmployeeStatus status, String search,
                                     Pageable pageable) {
        pageable.getSort().forEach(order -> {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sort property: " + order.getProperty());
            }
        });
        Long managerId = viewer.hrAdmin() ? null : findOwnRecord(viewer.email()).getId();
        String text = search == null ? "" : search.trim();
        return repository.search(departmentId, status, managerId, text, pageable).map(mapper::toDto);
    }

    /**
     * HR_ADMIN reads any record, a MANAGER their own and those of their direct reports. Any other record is a 404,
     * as if it did not exist: a manager cannot find out who works in the company outside their team.
     */
    public EmployeeDTO findById(CurrentUser viewer, Long id) {
        return mapper.toDto(findVisibleEntity(viewer, id));
    }

    // The record behind findById, for the services that show data of an employee (their leave balances)
    public Employee findVisibleEntity(CurrentUser viewer, Long id) {
        Employee employee = findEntityById(id);
        if (!viewer.hrAdmin() && !isSelfOrManagedBy(employee, findOwnRecord(viewer.email()))) {
            throw new ResourceNotFoundException("Employee", id);
        }
        return employee;
    }

    // The record of the caller: the employee whose email is their account's
    public EmployeeDTO findMe(String email) {
        return mapper.toDto(findOwnRecord(email));
    }

    public Employee findEntityById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", id));
    }

    // Locked until the commit: the contracts of this employee change in one transaction at a time
    public Employee lockById(Long id) {
        return repository.findForUpdateById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", id));
    }

    public Employee findOwnRecord(String email) {
        return repository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("No employee record for account " + email));
    }

    // The onboarding checklist and employee.created are written in the same transaction
    @Transactional
    public EmployeeDTO create(EmployeeRequest request) {
        checkEmployeeNumberIsFree(request.getEmployeeNumber());
        checkEmailIsFree(request.getEmail());
        Employee employee = mapper.toEntity(request);
        employee.setPosition(positionService.findEntityById(request.getPositionId()));
        employee.setManager(resolveManager(request.getManagerId(), null));
        Employee saved = repository.save(employee);
        checklists.onboard(saved);
        events.created(saved);
        return mapper.toDto(saved);
    }

    @Transactional
    public EmployeeDTO update(Long id, EmployeeRequest request) {
        Employee employee = findEntityById(id);
        if (!employee.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Employee %d has left the company".formatted(id));
        }
        if (!employee.getEmployeeNumber().equals(request.getEmployeeNumber())) {
            checkEmployeeNumberIsFree(request.getEmployeeNumber());
        }
        if (!employee.getEmail().equalsIgnoreCase(request.getEmail())) {
            checkEmailIsFree(request.getEmail());
        }
        // A contract never starts before the hire date (ContractService): the date cannot move past one
        if (request.getHireDate().isAfter(employee.getHireDate())
                && contractRepository.existsByEmployeeIdAndStartDateBefore(id, request.getHireDate())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Employee %d has a contract starting before %s".formatted(id, request.getHireDate()));
        }
        Employee manager = resolveManager(request.getManagerId(), employee);
        mapper.update(request, employee);
        employee.setPosition(positionService.findEntityById(request.getPositionId()));
        employee.setManager(manager);
        return mapper.toDto(employee);
    }

    /**
     * The employee leaves the company at the end of the given day: their contracts running past it end on it.
     * Refused while they still manage active employees (HR gives them another manager first), or when a contract
     * would only start after they left. Their row stays locked, like when a contract is added. Their offboarding
     * checklist and employee.terminated are written in the same transaction.
     */
    @Transactional
    public EmployeeDTO terminate(Long id, LocalDate terminationDate) {
        Employee employee = lockById(id);
        if (!employee.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Employee %d has already left the company".formatted(id));
        }
        if (terminationDate.isBefore(employee.getHireDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Employee %d cannot leave before their hire date (%s)".formatted(id, employee.getHireDate()));
        }
        long reports = repository.countByManagerIdAndStatus(id, EmployeeStatus.ACTIVE);
        if (reports > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Employee %d still manages %d active employee(s): give them another manager first"
                            .formatted(id, reports));
        }
        List<Contract> contracts = contractRepository.findByEmployeeIdOrderByStartDateDesc(id);
        contracts.stream()
                .filter(contract -> contract.getStartDate().isAfter(terminationDate))
                .findFirst()
                .ifPresent(contract -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Contract %d only starts on %s".formatted(contract.getId(), contract.getStartDate()));
                });
        contracts.stream()
                .filter(contract -> contract.runsAfter(terminationDate))
                .forEach(contract -> contract.endOn(terminationDate)); // saved by dirty checking
        employee.terminate(terminationDate);
        checklists.offboard(employee);
        events.terminated(employee);
        return mapper.toDto(employee);
    }

    private boolean isSelfOrManagedBy(Employee employee, Employee viewer) {
        return employee.getId().equals(viewer.getId())
                || employee.getManager() != null && employee.getManager().getId().equals(viewer.getId());
    }

    /**
     * The manager of an employee: an active employee, neither the employee themselves nor someone they manage,
     * directly or not (that would make a loop in the organization). {@code employee} is null on a creation.
     */
    private Employee resolveManager(Long managerId, Employee employee) {
        if (managerId == null) {
            return null;
        }
        if (employee != null && Objects.equals(managerId, employee.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An employee cannot be their own manager");
        }
        Employee manager = findEntityById(managerId);
        if (!manager.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Manager %d has left the company".formatted(managerId));
        }
        if (employee != null && employee.isInChainOf(manager)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Employee %d already manages employee %d, directly or not".formatted(employee.getId(), managerId));
        }
        return manager;
    }

    private void checkEmployeeNumberIsFree(String employeeNumber) {
        if (repository.existsByEmployeeNumber(employeeNumber)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Employee number already used: " + employeeNumber);
        }
    }

    private void checkEmailIsFree(String email) {
        if (repository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An employee already has the email " + email);
        }
    }
}
