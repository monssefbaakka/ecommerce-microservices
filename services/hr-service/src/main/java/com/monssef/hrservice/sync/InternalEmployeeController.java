package com.monssef.hrservice.sync;

import com.monssef.hrservice.sync.dto.EmployeeSyncRequest;
import com.monssef.hrservice.sync.dto.EmployeeSyncResult;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.regex.Pattern;

// For hr-sync-service only (role SERVICE): not routed by the gateway, hidden from Swagger UI
@Hidden
@RestController
@RequestMapping("/internal/employees")
@RequiredArgsConstructor
public class InternalEmployeeController {

    // The rule of EmployeeRequest.employeeNumber. Checked here rather than with a constraint on the path variable,
    // which would turn the errors of the body into a method validation error without its fields
    private static final Pattern EMPLOYEE_NUMBER = Pattern.compile("[A-Za-z0-9_-]{1,20}");

    private final EmployeeSyncService syncService;

    // Idempotent: the same employee sent twice is UNCHANGED the second time
    @PutMapping("/{employeeNumber}")
    public EmployeeSyncResult upsert(@PathVariable String employeeNumber,
                                     @Valid @RequestBody EmployeeSyncRequest request) {
        if (!EMPLOYEE_NUMBER.matcher(employeeNumber).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le matricule ne contient que des lettres, chiffres, - et _ (20 au plus)");
        }
        return syncService.upsert(employeeNumber, request);
    }
}
