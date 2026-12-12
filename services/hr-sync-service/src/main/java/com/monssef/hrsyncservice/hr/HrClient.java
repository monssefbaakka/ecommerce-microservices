package com.monssef.hrsyncservice.hr;

import com.monssef.hrsyncservice.client.RemoteCalls;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * What the import needs from hr-service: write an employee read in SAP. The call goes through the HrServiceApi
 * Feign client, with a SERVICE token, and through RemoteCalls: circuit breaker and retries.
 * A 400 / 404 / 409 of hr-service (an email already used, a manager not known yet) comes as a
 * ResponseStatusException with its message; hr-service down, not registered or failing gives a
 * ServiceUnavailableException.
 */
@Component
@RequiredArgsConstructor
public class HrClient {

    public static final String SERVICE = "HR service"; // in the 503 message: "HR service unavailable"

    private final HrServiceApi api;
    private final RemoteCalls hrServiceCalls;

    public EmployeeSyncResult upsert(String employeeNumber, EmployeeSyncRequest request) {
        return hrServiceCalls.call(() -> api.upsert(employeeNumber, request));
    }
}
