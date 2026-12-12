package com.monssef.hrsyncservice.sap;

import tools.jackson.databind.JsonNode;

/**
 * Reads one EmpEmployment of an OData v2 answer, with its expanded navigations:
 * <pre>
 * { "userId": "E002", "startDate": "/Date(1709251200000)/", "endDate": null,
 *   "userNav": { "email": "..." },
 *   "personNav": { "personalInfoNav": { "results": [ { "firstName": "...", "lastName": "..." } ] } },
 *   "jobInfoNav": { "results": [ { "department": "FIN", "jobCode": "ACC", "managerId": "E001" } ] } }
 * </pre>
 * PerPersonal and EmpJob are effective-dated: without a date in the query, SuccessFactors gives the record of today,
 * so the first of each list.
 */
final class EmpEmploymentReader {

    private EmpEmploymentReader() {
    }

    static SapEmployee read(JsonNode employment) {
        JsonNode personal = first(employment.path("personNav").path("personalInfoNav"));
        JsonNode job = first(employment.path("jobInfoNav"));
        return new SapEmployee(
                text(employment.path("userId")),
                text(personal.path("firstName")),
                text(personal.path("lastName")),
                text(employment.path("userNav").path("email")),
                ODataDates.parse(text(employment.path("startDate"))),
                ODataDates.parse(text(employment.path("endDate"))),
                text(job.path("department")),
                text(job.path("jobCode")),
                text(job.path("managerId")));
    }

    // A navigation to many: { "results": [...] }; a missing node when the list is empty or not expanded
    private static JsonNode first(JsonNode navigation) {
        return navigation.path("results").path(0);
    }

    // null for a missing, null or blank value
    private static String text(JsonNode node) {
        String value = node.isValueNode() && !node.isNull() ? node.asString() : null;
        return value == null || value.isBlank() ? null : value.trim();
    }
}
