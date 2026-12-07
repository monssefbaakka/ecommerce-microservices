package com.monssef.hrservice.department;

import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.department.dto.DepartmentDTO;
import com.monssef.hrservice.department.dto.DepartmentRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DepartmentService {

    private final DepartmentRepository repository;
    private final DepartmentMapper mapper;

    public List<DepartmentDTO> findAll() {
        return repository.findAll(Sort.by("name")).stream()
                .map(mapper::toDto)
                .toList();
    }

    public DepartmentDTO findById(Long id) {
        return mapper.toDto(findEntityById(id));
    }

    // Entity access for PositionService, which links a position to its department
    public Department findEntityById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department", id));
    }

    @Transactional
    public DepartmentDTO create(DepartmentRequest request) {
        String code = normalize(request.getCode());
        checkCodeIsFree(code);
        checkNameIsFree(request.getName());
        Department department = mapper.toEntity(request);
        department.setCode(code);
        return mapper.toDto(repository.save(department));
    }

    @Transactional
    public DepartmentDTO update(Long id, DepartmentRequest request) {
        Department department = findEntityById(id);
        String code = normalize(request.getCode());
        if (!department.getCode().equals(code)) {
            checkCodeIsFree(code);
        }
        if (!department.getName().equalsIgnoreCase(request.getName())) {
            checkNameIsFree(request.getName());
        }
        mapper.update(request, department);
        department.setCode(code);
        return mapper.toDto(department); // managed entity: Hibernate saves the changes at commit
    }

    @Transactional
    public void delete(Long id) {
        Department department = findEntityById(id);
        try {
            repository.delete(department);
            repository.flush(); // runs the DELETE now so a foreign key violation is detected here
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Department still has positions");
        }
    }

    private void checkCodeIsFree(String code) {
        if (repository.existsByCode(code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Department code already used: " + code);
        }
    }

    private void checkNameIsFree(String name) {
        if (repository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Department already exists: " + name);
        }
    }

    private String normalize(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }
}
