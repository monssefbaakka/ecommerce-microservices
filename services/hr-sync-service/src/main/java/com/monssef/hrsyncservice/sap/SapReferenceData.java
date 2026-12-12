package com.monssef.hrsyncservice.sap;

import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/**
 * The names behind the codes of an employment: the department (FODepartment) and the job code (FOJobCode). An import
 * of hundreds of employees needs a few dozen of them, again and again: each one is kept in Redis for an hour
 * (CacheConfig), shared by the instances, instead of one call to SAP per employee.
 * A code SAP does not know is not kept: it is asked for again on the next employee, once it may have been created.
 */
@Component
@RequiredArgsConstructor
public class SapReferenceData {

    public static final String DEPARTMENTS = "sap-departments";
    public static final String JOB_CODES = "sap-job-codes";

    private final SapClient sap;

    // null when SAP has no department with this code
    @Cacheable(cacheNames = DEPARTMENTS, unless = "#result == null")
    public String departmentName(String code) {
        return sap.departmentName(code).orElse(null);
    }

    // null when SAP has no job code with this code
    @Cacheable(cacheNames = JOB_CODES, unless = "#result == null")
    public String jobTitle(String code) {
        return sap.jobTitle(code).orElse(null);
    }
}
