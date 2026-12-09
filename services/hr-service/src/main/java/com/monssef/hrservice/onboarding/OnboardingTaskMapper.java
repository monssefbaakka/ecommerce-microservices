package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.onboarding.dto.OnboardingTaskDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface OnboardingTaskMapper {

    @Mapping(target = "employeeId", source = "employee.id")
    OnboardingTaskDTO toDto(OnboardingTask task);
}
