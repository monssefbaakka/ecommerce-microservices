package com.monssef.hrservice.leave;

import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.leave.dto.LeaveTypeDTO;
import com.monssef.hrservice.leave.dto.LeaveTypeRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaveTypeServiceTest {

    @Mock
    private LeaveTypeRepository repository;

    @Spy
    private LeaveTypeMapper mapper = Mappers.getMapper(LeaveTypeMapper.class);

    @InjectMocks
    private LeaveTypeService service;

    @Test
    void findAll_shouldReturnTheTypesSortedByName() {
        when(repository.findAll(Sort.by("name"))).thenReturn(List.of(
                LeaveFixtures.annual(), LeaveFixtures.sick()));

        assertThat(service.findAll()).extracting(LeaveTypeDTO::getCode).containsExactly("ANNUAL", "SICK");
    }

    @Test
    void findById_shouldThrow404_whenUnknown() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Leave type with id 99 not found");
    }

    @Test
    void create_shouldStoreTheCodeInUpperCase() {
        when(repository.save(any(LeaveType.class))).thenAnswer(invocation -> invocation.getArgument(0));

        LeaveTypeDTO result = service.create(new LeaveTypeRequest(" paternity ", "Congé de paternité", 15));

        assertThat(result.getCode()).isEqualTo("PATERNITY");
        assertThat(result.getAnnualDays()).isEqualTo(15);
    }

    @Test
    void create_shouldThrow409_whenTheCodeIsTaken() {
        when(repository.existsByCode("ANNUAL")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new LeaveTypeRequest("annual", "Autre", 10)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Leave type code already used: ANNUAL");
        verify(repository, never()).save(any());
    }

    @Test
    void update_shouldDropTheAllowance_whenAnnualDaysIsLeftOut() {
        LeaveType annual = LeaveFixtures.annual();
        when(repository.findById(1L)).thenReturn(Optional.of(annual));

        LeaveTypeDTO result = service.update(1L, new LeaveTypeRequest("ANNUAL", "Congé annuel", null));

        assertThat(result.getAnnualDays()).isNull();
        assertThat(annual.hasBalance()).isFalse();
    }

    @Test
    void update_shouldThrow409_whenTheNewNameIsTaken() {
        when(repository.findById(1L)).thenReturn(Optional.of(LeaveFixtures.annual()));
        when(repository.existsByNameIgnoreCase("Congé maladie")).thenReturn(true);

        assertThatThrownBy(() -> service.update(1L, new LeaveTypeRequest("ANNUAL", "Congé maladie", 18)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Leave type already exists: Congé maladie");
    }
}
