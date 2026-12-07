package com.monssef.hrservice.department;

import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.department.dto.DepartmentDTO;
import com.monssef.hrservice.department.dto.DepartmentRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DepartmentServiceTest {

    @Mock
    private DepartmentRepository repository;

    @Spy
    private DepartmentMapper mapper = Mappers.getMapper(DepartmentMapper.class);

    @InjectMocks
    private DepartmentService service;

    @Test
    void findAll_shouldReturnTheDepartmentsSortedByName() {
        when(repository.findAll(Sort.by("name"))).thenReturn(List.of(
                department(2L, "FIN", "Finance"), department(1L, "IT", "IT")));

        List<DepartmentDTO> result = service.findAll();

        assertThat(result).extracting(DepartmentDTO::getCode).containsExactly("FIN", "IT");
    }

    @Test
    void findById_shouldThrow404_whenUnknown() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Department with id 99 not found");
    }

    @Test
    void create_shouldStoreTheCodeInUpperCase() {
        when(repository.save(any(Department.class))).thenAnswer(invocation -> {
            Department department = invocation.getArgument(0);
            department.setId(1L);
            return department;
        });

        DepartmentDTO result = service.create(new DepartmentRequest(" fin ", "Finance", "Accounting"));

        ArgumentCaptor<Department> captor = ArgumentCaptor.forClass(Department.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getCode()).isEqualTo("FIN");
        assertThat(captor.getValue().getName()).isEqualTo("Finance");
        assertThat(result.getId()).isEqualTo(1L);
        verify(repository).existsByCode("FIN");
    }

    @Test
    void create_shouldThrow409_whenCodeAlreadyUsed() {
        when(repository.existsByCode("FIN")).thenReturn(true);

        assertConflict(() -> service.create(new DepartmentRequest("fin", "Finance", null)));

        verify(repository, never()).save(any());
    }

    @Test
    void create_shouldThrow409_whenNameAlreadyUsed() {
        when(repository.existsByNameIgnoreCase("Finance")).thenReturn(true);

        assertConflict(() -> service.create(new DepartmentRequest("FIN", "Finance", null)));

        verify(repository, never()).save(any());
    }

    @Test
    void update_shouldChangeTheManagedEntity() {
        Department department = department(1L, "FIN", "Finance");
        when(repository.findById(1L)).thenReturn(Optional.of(department));

        DepartmentDTO result = service.update(1L, new DepartmentRequest("acc", "Accounting", "Books"));

        assertThat(department.getCode()).isEqualTo("ACC");
        assertThat(department.getName()).isEqualTo("Accounting");
        assertThat(department.getDescription()).isEqualTo("Books");
        assertThat(result.getCode()).isEqualTo("ACC");
        verify(repository, never()).save(any()); // dirty checking saves it at commit
    }

    @Test
    void update_shouldNotCheckUniqueness_whenCodeAndNameAreKept() {
        Department department = department(1L, "FIN", "Finance");
        when(repository.findById(1L)).thenReturn(Optional.of(department));

        service.update(1L, new DepartmentRequest("fin", "FINANCE", "New description"));

        verify(repository, never()).existsByCode(anyString());
        verify(repository, never()).existsByNameIgnoreCase(anyString());
        assertThat(department.getName()).isEqualTo("FINANCE");
    }

    @Test
    void update_shouldThrow409_whenNewCodeAlreadyUsed() {
        Department department = department(1L, "FIN", "Finance");
        when(repository.findById(1L)).thenReturn(Optional.of(department));
        when(repository.existsByCode("IT")).thenReturn(true);

        assertConflict(() -> service.update(1L, new DepartmentRequest("IT", "Finance", null)));

        assertThat(department.getCode()).isEqualTo("FIN");
    }

    @Test
    void update_shouldThrow409_whenNewNameAlreadyUsed() {
        Department department = department(1L, "FIN", "Finance");
        when(repository.findById(1L)).thenReturn(Optional.of(department));
        when(repository.existsByNameIgnoreCase("IT")).thenReturn(true);

        assertConflict(() -> service.update(1L, new DepartmentRequest("FIN", "IT", null)));

        assertThat(department.getName()).isEqualTo("Finance");
    }

    @Test
    void delete_shouldDeleteAndFlush() {
        Department department = department(1L, "FIN", "Finance");
        when(repository.findById(1L)).thenReturn(Optional.of(department));

        service.delete(1L);

        verify(repository).delete(department);
        verify(repository).flush();
    }

    @Test
    void delete_shouldThrow409_whenPositionsStillUseIt() {
        when(repository.findById(1L)).thenReturn(Optional.of(department(1L, "FIN", "Finance")));
        doThrow(new DataIntegrityViolationException("positions_department_id_fkey")).when(repository).flush();

        assertThatThrownBy(() -> service.delete(1L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Department still has positions");
    }

    @Test
    void delete_shouldThrow404_whenUnknown() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(99L)).isInstanceOf(ResourceNotFoundException.class);

        verify(repository, never()).delete(any());
    }

    private void assertConflict(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    static Department department(Long id, String code, String name) {
        Department department = new Department();
        department.setId(id);
        department.setCode(code);
        department.setName(name);
        return department;
    }
}
