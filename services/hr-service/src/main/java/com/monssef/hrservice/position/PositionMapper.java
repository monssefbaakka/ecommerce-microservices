package com.monssef.hrservice.position;

import com.monssef.hrservice.position.dto.PositionDTO;
import com.monssef.hrservice.position.dto.PositionRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface PositionMapper {

    @Mapping(target = "departmentId", source = "department.id")
    @Mapping(target = "departmentName", source = "department.name")
    PositionDTO toDto(Position position);

    // The department is looked up by PositionService from departmentId
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    Position toEntity(PositionRequest request);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    void update(PositionRequest request, @MappingTarget Position position);
}
