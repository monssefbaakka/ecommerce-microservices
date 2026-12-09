package com.monssef.hrservice.onboarding;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OnboardingTaskRepository extends JpaRepository<OnboardingTask, Long> {

    // In the order of the configuration. Not by type here: stored as text, OFFBOARDING would come first
    List<OnboardingTask> findByEmployeeIdOrderBySortOrderAsc(Long employeeId);

    List<OnboardingTask> findByEmployeeIdAndTypeOrderBySortOrderAsc(Long employeeId, TaskType type);

    Optional<OnboardingTask> findByIdAndEmployeeId(Long id, Long employeeId);

    boolean existsByEmployeeIdAndType(Long employeeId, TaskType type);
}
