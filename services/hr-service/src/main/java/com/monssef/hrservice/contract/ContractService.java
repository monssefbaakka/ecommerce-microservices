package com.monssef.hrservice.contract;

import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.contract.dto.ContractDTO;
import com.monssef.hrservice.contract.dto.ContractRequest;
import com.monssef.hrservice.employee.Employee;
import com.monssef.hrservice.employee.EmployeeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ContractService {

    private final ContractRepository repository;
    private final EmployeeService employeeService;
    private final ContractMapper mapper;

    public List<ContractDTO> findByEmployee(Long employeeId) {
        Employee employee = employeeService.findEntityById(employeeId); // 404 for an unknown employee
        return toDtos(repository.findByEmployeeIdOrderByStartDateDesc(employee.getId()));
    }

    // The contracts of the caller, from the record whose email is their account's
    public List<ContractDTO> findMine(String email) {
        Employee employee = employeeService.findOwnRecord(email);
        return toDtos(repository.findByEmployeeIdOrderByStartDateDesc(employee.getId()));
    }

    public ContractDTO findById(Long id) {
        return mapper.toDto(findEntityById(id));
    }

    /**
     * Adds a contract to an active employee. The employee's row stays locked until the commit: two contracts
     * added at the same moment are checked one after the other, so they cannot overlap.
     */
    @Transactional
    public ContractDTO create(Long employeeId, ContractRequest request) {
        Employee employee = employeeService.lockById(employeeId);
        if (!employee.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Employee %d has left the company".formatted(employeeId));
        }
        checkDates(employee, request);
        repository.findByEmployeeIdOrderByStartDateDesc(employeeId).stream()
                .filter(existing -> existing.overlaps(request.getStartDate(), request.getEndDate()))
                .findFirst()
                .ifPresent(existing -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "The contract overlaps contract %d (%s to %s)".formatted(existing.getId(),
                                    existing.getStartDate(), existing.getEndDate() == null ? "open" : existing.getEndDate()));
                });
        Contract contract = mapper.toEntity(request);
        contract.setEmployee(employee);
        return mapper.toDto(repository.save(contract));
    }

    // Shortens a contract: a CDI that ends, or a CDD stopped early. Running it longer is a new contract
    @Transactional
    public ContractDTO end(Long id, LocalDate endDate) {
        Contract contract = findEntityById(id);
        contract.endOn(endDate); // saved by dirty checking
        return mapper.toDto(contract);
    }

    private void checkDates(Employee employee, ContractRequest request) {
        ContractType type = request.getType();
        if (type.isEndDateRequired() && request.getEndDate() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A %s contract needs an end date".formatted(type));
        }
        if (!type.isEndDateRequired() && request.getEndDate() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A %s contract has no end date when it is signed".formatted(type));
        }
        if (request.getEndDate() != null && request.getEndDate().isBefore(request.getStartDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The contract ends before it starts");
        }
        if (request.getStartDate().isBefore(employee.getHireDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The contract starts before the hire date (%s)".formatted(employee.getHireDate()));
        }
    }

    private Contract findEntityById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Contract", id));
    }

    private List<ContractDTO> toDtos(List<Contract> contracts) {
        return contracts.stream().map(mapper::toDto).toList();
    }
}
