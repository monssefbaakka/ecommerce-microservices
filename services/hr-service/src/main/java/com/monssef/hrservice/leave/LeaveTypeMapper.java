package com.monssef.hrservice.leave;

import com.monssef.hrservice.leave.dto.LeaveTypeDTO;
import com.monssef.hrservice.leave.dto.LeaveTypeRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface LeaveTypeMapper {

    LeaveTypeDTO toDto(LeaveType leaveType);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    LeaveType toEntity(LeaveTypeRequest request);

    // Copies the request onto a managed entity: Hibernate saves the changes at commit
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    void update(LeaveTypeRequest request, @MappingTarget LeaveType leaveType);
}
