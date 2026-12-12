package com.monssef.hrsyncservice.hr;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * The /internal endpoints of hr-service, as a Feign client. No url: "hr-service" is the Eureka name, resolved by
 * the LoadBalancer on each call and spread over the instances. Used through HrClient.
 */
@FeignClient(name = "hr-service", path = "/internal", configuration = HrServiceFeignConfig.class)
public interface HrServiceApi {

    // Creates or updates the employee with this number; idempotent
    @PutMapping("/employees/{employeeNumber}")
    EmployeeSyncResult upsert(@PathVariable("employeeNumber") String employeeNumber,
                              @RequestBody EmployeeSyncRequest request);
}
