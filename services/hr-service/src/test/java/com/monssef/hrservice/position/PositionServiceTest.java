package com.monssef.hrservice.position;

import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.department.Department;
import com.monssef.hrservice.department.DepartmentService;
import com.monssef.hrservice.position.dto.PositionDTO;
import com.monssef.hrservice.position.dto.PositionRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PositionServiceTest {

    @Mock
    private PositionRepository repository;

    @Mock
    private DepartmentService departmentService;

    @Spy
    private PositionMapper mapper = Mappers.getMapper(PositionMapper.class);

    @InjectMocks
    private PositionService service;

    private final Department finance = department(1L, "FIN", "Finance");
    private final Department it = department(2L, "IT", "IT");

    @Test
    void findAll_shouldReturnEveryPositionWithItsDepartment() {
        when(repository.findAllBy(Sort.by("title"))).thenReturn(List.of(position(1L, "Accountant", finance)));

        List<PositionDTO> result = service.findAll(null);

        assertThat(result).singleElement().satisfies(dto -> {
            assertThat(dto.getTitle()).isEqualTo("Accountant");
            assertThat(dto.getDepartmentId()).isEqualTo(1L);
            assertThat(dto.getDepartmentName()).isEqualTo("Finance");
        });
    }

    @Test
    void findAll_shouldFilterByDepartment() {
        when(repository.findByDepartmentId(2L, Sort.by("title"))).thenReturn(List.of(position(2L, "Developer", it)));

        assertThat(service.findAll(2L)).extracting(PositionDTO::getTitle).containsExactly("Developer");
        verify(repository, never()).findAllBy(any());
    }

    @Test
    void create_shouldLinkThePositionToItsDepartment() {
        when(departmentService.findEntityById(1L)).thenReturn(finance);
        when(repository.save(any(Position.class))).thenAnswer(invocation -> {
            Position position = invocation.getArgument(0);
            position.setId(5L);
            return position;
        });

        PositionDTO result = service.create(new PositionRequest("Accountant", null, 1L));

        assertThat(result.getId()).isEqualTo(5L);
        assertThat(result.getDepartmentName()).isEqualTo("Finance");
    }

    @Test
    void create_shouldThrow404_whenDepartmentUnknown() {
        when(departmentService.findEntityById(99L)).thenThrow(new ResourceNotFoundException("Department", 99L));

        assertThatThrownBy(() -> service.create(new PositionRequest("Accountant", null, 99L)))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(repository, never()).save(any());
    }

    @Test
    void create_shouldThrow409_whenTitleAlreadyUsedInTheDepartment() {
        when(departmentService.findEntityById(1L)).thenReturn(finance);
        when(repository.existsByDepartmentIdAndTitleIgnoreCase(1L, "accountant")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new PositionRequest("accountant", null, 1L)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Position already exists in department FIN: accountant");
    }

    @Test
    void update_shouldMoveThePositionToAnotherDepartment() {
        Position position = position(1L, "Analyst", finance);
        when(repository.findById(1L)).thenReturn(Optional.of(position));
        when(departmentService.findEntityById(2L)).thenReturn(it);

        PositionDTO result = service.update(1L, new PositionRequest("Analyst", "Data", 2L));

        assertThat(position.getDepartment()).isSameAs(it);
        assertThat(result.getDepartmentId()).isEqualTo(2L);
        verify(repository).existsByDepartmentIdAndTitleIgnoreCase(2L, "Analyst"); // checked in the new department
    }

    @Test
    void update_shouldNotCheckTheTitle_whenOnlyItsCaseChanges() {
        Position position = position(1L, "Analyst", finance);
        when(repository.findById(1L)).thenReturn(Optional.of(position));
        when(departmentService.findEntityById(1L)).thenReturn(finance);

        service.update(1L, new PositionRequest("ANALYST", null, 1L));

        verify(repository, never()).existsByDepartmentIdAndTitleIgnoreCase(anyLong(), anyString());
        assertThat(position.getTitle()).isEqualTo("ANALYST");
    }

    @Test
    void delete_shouldThrow409_whenEmployeesHoldIt() {
        when(repository.findById(1L)).thenReturn(Optional.of(position(1L, "Analyst", finance)));
        doThrow(new DataIntegrityViolationException("employees_position_id_fkey")).when(repository).flush();

        assertThatThrownBy(() -> service.delete(1L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Position is still held by employees")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void findById_shouldThrow404_whenUnknown() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Position with id 99 not found");
    }

    static Department department(Long id, String code, String name) {
        Department department = new Department();
        department.setId(id);
        department.setCode(code);
        department.setName(name);
        return department;
    }

    static Position position(Long id, String title, Department department) {
        Position position = new Position();
        position.setId(id);
        position.setTitle(title);
        position.setDepartment(department);
        return position;
    }
}
