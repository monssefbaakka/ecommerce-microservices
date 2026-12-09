package com.monssef.hrservice.payroll;

import com.monssef.hrservice.payroll.dto.PayslipDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PayslipMapper {

    @Mapping(target = "employeeId", source = "employee.id")
    @Mapping(target = "employeeNumber", source = "employee.employeeNumber")
    @Mapping(target = "employeeName", source = "employee.fullName")
    @Mapping(target = "contractId", source = "contract.id")
    @Mapping(target = "contractType", source = "contract.type")
    PayslipDTO toDto(Payslip payslip);
}
