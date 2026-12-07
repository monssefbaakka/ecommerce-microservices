package com.monssef.hrservice.contract;

import com.monssef.hrservice.contract.dto.ContractDTO;
import com.monssef.hrservice.contract.dto.ContractRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ContractMapper {

    @Mapping(target = "employeeId", source = "employee.id")
    ContractDTO toDto(Contract contract);

    // The employee comes from the URL, checked and locked by ContractService
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    Contract toEntity(ContractRequest request);
}
