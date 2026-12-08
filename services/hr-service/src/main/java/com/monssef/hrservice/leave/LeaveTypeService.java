package com.monssef.hrservice.leave;

import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.leave.dto.LeaveTypeDTO;
import com.monssef.hrservice.leave.dto.LeaveTypeRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;

/**
 * The kinds of leave. None is ever deleted: requests point at them. A change of annualDays applies to the
 * balances opened afterwards; a balance already opened for a year keeps its days.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LeaveTypeService {

    private final LeaveTypeRepository repository;
    private final LeaveTypeMapper mapper;

    public List<LeaveTypeDTO> findAll() {
        return findAllEntities().stream().map(mapper::toDto).toList();
    }

    public List<LeaveType> findAllEntities() {
        return repository.findAll(Sort.by("name"));
    }

    public LeaveTypeDTO findById(Long id) {
        return mapper.toDto(findEntityById(id));
    }

    public LeaveType findEntityById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Leave type", id));
    }

    @Transactional
    public LeaveTypeDTO create(LeaveTypeRequest request) {
        String code = normalize(request.getCode());
        checkCodeIsFree(code);
        checkNameIsFree(request.getName());
        LeaveType leaveType = mapper.toEntity(request);
        leaveType.setCode(code);
        return mapper.toDto(repository.save(leaveType));
    }

    @Transactional
    public LeaveTypeDTO update(Long id, LeaveTypeRequest request) {
        LeaveType leaveType = findEntityById(id);
        String code = normalize(request.getCode());
        if (!leaveType.getCode().equals(code)) {
            checkCodeIsFree(code);
        }
        if (!leaveType.getName().equalsIgnoreCase(request.getName())) {
            checkNameIsFree(request.getName());
        }
        mapper.update(request, leaveType);
        leaveType.setCode(code);
        return mapper.toDto(leaveType);
    }

    private void checkCodeIsFree(String code) {
        if (repository.existsByCode(code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Leave type code already used: " + code);
        }
    }

    private void checkNameIsFree(String name) {
        if (repository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Leave type already exists: " + name);
        }
    }

    private String normalize(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }
}
