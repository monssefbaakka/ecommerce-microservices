package com.monssef.hrservice.attendance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    Optional<Attendance> findByEmployeeIdAndWorkDate(Long employeeId, LocalDate workDate);

    // The days an employee checked in from start to end, both included
    List<Attendance> findByEmployeeIdAndWorkDateBetweenOrderByWorkDate(Long employeeId, LocalDate start,
                                                                       LocalDate end);
}
