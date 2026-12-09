package com.monssef.hrservice.attendance;

import com.monssef.hrservice.attendance.dto.AttendanceDayDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AttendanceMapper {

    @Mapping(target = "date", source = "workDate")
    AttendanceDayDTO toDto(Attendance attendance);
}
