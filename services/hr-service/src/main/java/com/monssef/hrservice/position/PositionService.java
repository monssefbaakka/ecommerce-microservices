package com.monssef.hrservice.position;

import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.department.Department;
import com.monssef.hrservice.department.DepartmentService;
import com.monssef.hrservice.position.dto.PositionDTO;
import com.monssef.hrservice.position.dto.PositionRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PositionService {

    private static final Sort BY_TITLE = Sort.by("title");

    private final PositionRepository repository;
    private final DepartmentService departmentService;
    private final PositionMapper mapper;

    // All of them, or those of one department
    public List<PositionDTO> findAll(Long departmentId) {
        List<Position> positions = departmentId == null
                ? repository.findAllBy(BY_TITLE)
                : repository.findByDepartmentId(departmentId, BY_TITLE);
        return positions.stream().map(mapper::toDto).toList();
    }

    public PositionDTO findById(Long id) {
        return mapper.toDto(findEntityById(id));
    }

    // Entity access for EmployeeService, which gives an employee their position
    public Position findEntityById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Position", id));
    }

    @Transactional
    public PositionDTO create(PositionRequest request) {
        Department department = departmentService.findEntityById(request.getDepartmentId());
        checkTitleIsFree(department, request.getTitle());
        Position position = mapper.toEntity(request);
        position.setDepartment(department);
        return mapper.toDto(repository.save(position));
    }

    @Transactional
    public PositionDTO update(Long id, PositionRequest request) {
        Position position = findEntityById(id);
        Department department = departmentService.findEntityById(request.getDepartmentId());
        boolean sameDepartment = position.getDepartment().getId().equals(department.getId());
        if (!sameDepartment || !position.getTitle().equalsIgnoreCase(request.getTitle())) {
            checkTitleIsFree(department, request.getTitle());
        }
        mapper.update(request, position);
        position.setDepartment(department);
        return mapper.toDto(position);
    }

    @Transactional
    public void delete(Long id) {
        Position position = findEntityById(id);
        try {
            repository.delete(position);
            repository.flush(); // a foreign key violation is detected here, not at commit
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Position is still held by employees");
        }
    }

    private void checkTitleIsFree(Department department, String title) {
        if (repository.existsByDepartmentIdAndTitleIgnoreCase(department.getId(), title)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Position already exists in department %s: %s".formatted(department.getCode(), title));
        }
    }
}
