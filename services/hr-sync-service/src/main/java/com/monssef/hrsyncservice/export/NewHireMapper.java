package com.monssef.hrsyncservice.export;

import com.monssef.hrsyncservice.sap.ODataDates;
import com.monssef.hrsyncservice.sap.SapClient;
import com.monssef.hrsyncservice.sap.SapProperties;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The entities of a hire in SAP SuccessFactors, for one upsert, in the order SuccessFactors needs them: the User, the
 * person, their employment, its first job, their personal data and their email. Each one names its key in
 * __metadata.uri. The field by field mapping is in docs/sap-integration.md.
 * The job title is the title of the position in hr-service, the job code is left to SAP: hr-service has none.
 */
@Component
public class NewHireMapper {

    private static final DateTimeFormatter ODATA_DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'00:00:00");
    private static final String NO_MANAGER = "NO_MANAGER";

    private final SapProperties.Hire hire;

    public NewHireMapper(SapProperties properties) {
        this.hire = properties.hire();
    }

    public List<Map<String, Object>> entities(EmployeeCreated employee) {
        String id = employee.employeeNumber();
        String key = SapClient.literal(id);
        String start = ODataDates.format(employee.hireDate());
        String startKey = "datetime'" + employee.hireDate().format(ODATA_DATETIME) + "'";
        return List.of(
                entity("User(" + key + ")",
                        "userId", id, "username", id, "status", "active",
                        "firstName", employee.employeeFirstName(), "lastName", employee.employeeLastName(),
                        "email", employee.employeeEmail(), "hireDate", start),
                entity("PerPerson(" + key + ")", "personIdExternal", id),
                entity("EmpEmployment(personIdExternal=" + key + ",userId=" + key + ")",
                        "personIdExternal", id, "userId", id, "startDate", start),
                entity("EmpJob(seqNumber=1L,startDate=" + startKey + ",userId=" + key + ")",
                        "userId", id, "startDate", start, "seqNumber", "1",
                        "company", hire.company(), "eventReason", hire.eventReason(),
                        "department", employee.departmentCode(), "jobTitle", employee.positionTitle(),
                        "managerId", employee.managerEmployeeNumber() == null ? NO_MANAGER : employee.managerEmployeeNumber()),
                entity("PerPersonal(personIdExternal=" + key + ",startDate=" + startKey + ")",
                        "personIdExternal", id, "startDate", start,
                        "firstName", employee.employeeFirstName(), "lastName", employee.employeeLastName()),
                entity("PerEmail(emailType=" + SapClient.literal(hire.emailType()) + ",personIdExternal=" + key + ")",
                        "personIdExternal", id, "emailType", hire.emailType(),
                        "emailAddress", employee.employeeEmail(), "isPrimary", true));
    }

    // uri, then the fields as name, value pairs, in this order
    private static Map<String, Object> entity(String uri, Object... fields) {
        Map<String, Object> entity = new LinkedHashMap<>();
        entity.put("__metadata", Map.of("uri", uri));
        for (int i = 0; i < fields.length; i += 2) {
            entity.put((String) fields[i], fields[i + 1]);
        }
        return entity;
    }
}
