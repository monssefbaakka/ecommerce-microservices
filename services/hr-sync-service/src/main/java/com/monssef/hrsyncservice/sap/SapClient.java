package com.monssef.hrsyncservice.sap;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.MissingNode;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * The OData v2 API of SAP SuccessFactors (/odata/v2), read with the OAuth2 token of SapTokenProvider and through
 * SapCalls (circuit breaker, retries). Each method is one or a few GET; the answers are JSON ($format=json):
 * { "d": { "results": [...], "__next": "..." } }.
 */
public class SapClient {

    static final String ODATA = "/odata/v2/";

    // The fields read for an employee, across the navigations of EmpEmployment: nothing else comes back
    static final String EMPLOYMENT_SELECT = String.join(",",
            "userId", "startDate", "endDate",
            "userNav/email",
            "personNav/personalInfoNav/firstName", "personNav/personalInfoNav/lastName",
            "jobInfoNav/department", "jobInfoNav/jobCode", "jobInfoNav/managerId");
    static final String EMPLOYMENT_EXPAND = "userNav,personNav/personalInfoNav,jobInfoNav";

    private final RestClient http;
    private final SapTokenProvider tokens;
    private final SapCalls calls;
    private final SapProperties properties;

    public SapClient(RestClient http, SapTokenProvider tokens, SapCalls calls, SapProperties properties) {
        this.http = http;
        this.tokens = tokens;
        this.calls = calls;
        this.properties = properties;
    }

    /**
     * Every employment of the tenant, page after page: SuccessFactors gives at most pageSize of them and the address
     * of the next page in __next, until the last page, which has none. Snapshot paging: a page is not shifted by an
     * employee added in SAP during the import.
     */
    public List<SapEmployee> employees() {
        List<SapEmployee> employees = new ArrayList<>();
        URI next = odata("EmpEmployment")
                .queryParam("$select", EMPLOYMENT_SELECT)
                .queryParam("$expand", EMPLOYMENT_EXPAND)
                .queryParam("paging", "snapshot")
                .queryParam("customPageSize", properties.pageSize())
                .encode().build().toUri();
        while (next != null) {
            URI page = next;
            JsonNode d = calls.call("GET EmpEmployment", () -> get(page)).path("d");
            d.path("results").forEach(employment -> employees.add(EmpEmploymentReader.read(employment)));
            next = nextPage(d, page);
        }
        return employees;
    }

    // true when SAP already has a User with this id: an employee imported from SAP, or already sent
    public boolean userExists(String userId) {
        URI uri = UriComponentsBuilder.fromUriString(properties.baseUrl())
                .path(ODATA + "User(" + literal(userId) + ")")
                .queryParam("$format", "json")
                .queryParam("$select", "userId")
                .encode().build().toUri();
        return calls.call("GET User", () -> {
            try {
                get(uri);
                return true;
            } catch (HttpClientErrorException.NotFound e) {
                return false;
            }
        });
    }

    /**
     * Creates or updates entities in one call (POST /odata/v2/upsert), in the order given: SuccessFactors needs a
     * person before their employment, an employment before its job. It answers 200 even when an entity is refused:
     * the status of each one is in the answer, and any ERROR makes a SapRejectedException with the messages of SAP.
     * Sent again as it is, an upsert gives the same entities: retried like a read.
     */
    public void upsert(List<Map<String, Object>> entities) {
        URI uri = UriComponentsBuilder.fromUriString(properties.baseUrl()).path(ODATA + "upsert")
                .queryParam("$format", "json").encode().build().toUri();
        JsonNode answer = calls.call("POST upsert", () -> authorized(token -> http.post().uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(entities)
                .retrieve()
                .body(JsonNode.class)));
        JsonNode results = answer == null ? MissingNode.getInstance() : answer.path("d");
        List<String> refused = new ArrayList<>();
        results.forEach(result -> {
            if (!"OK".equalsIgnoreCase(result.path("status").asString(""))) {
                refused.add(result.path("key").asString("?") + ": " + result.path("message").asString("no message"));
            }
        });
        if (refused.isEmpty() && results.isEmpty()) {
            refused.add("no status in the answer");
        }
        if (!refused.isEmpty()) {
            throw new SapRejectedException("Upsert refused by SAP: " + String.join("; ", refused));
        }
    }

    // The name of a department (FODepartment, effective-dated: the record of today), by its external code
    public Optional<String> departmentName(String code) {
        return nameOf("FODepartment", code);
    }

    // The name of a job code (FOJobCode), by its external code: the title of the position in hr-service
    public Optional<String> jobTitle(String code) {
        return nameOf("FOJobCode", code);
    }

    private Optional<String> nameOf(String entity, String code) {
        URI uri = odata(entity)
                .queryParam("$select", "externalCode,name")
                .queryParam("$filter", "externalCode eq " + literal(code))
                .encode().build().toUri();
        JsonNode name = calls.call("GET " + entity, () -> get(uri)).path("d").path("results").path(0).path("name");
        return name.isString() && !name.asString().isBlank() ? Optional.of(name.asString().trim()) : Optional.empty();
    }

    // __next is a whole address: followed only on the host of the tenant, the token never goes anywhere else
    private URI nextPage(JsonNode d, URI current) {
        JsonNode next = d.path("__next");
        if (!next.isString() || next.asString().isBlank()) {
            return null;
        }
        URI uri = URI.create(next.asString());
        URI base = URI.create(properties.baseUrl());
        if (!Objects.equals(uri.getScheme(), base.getScheme()) || !Objects.equals(uri.getAuthority(), base.getAuthority())) {
            throw new SapRejectedException("The next page is on another server: " + uri.getAuthority());
        }
        if (uri.equals(current)) {
            throw new SapRejectedException("The next page is the same page: " + uri);
        }
        return uri;
    }

    private JsonNode get(URI uri) {
        return authorized(token -> http.get().uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class));
    }

    // A token refused once (revoked, expired early) is asked for again, and the request sent again with it
    private <T> T authorized(Function<String, T> request) {
        try {
            return request.apply(tokens.token());
        } catch (HttpClientErrorException.Unauthorized e) {
            tokens.invalidate();
            return request.apply(tokens.token());
        }
    }

    private UriComponentsBuilder odata(String entity) {
        return UriComponentsBuilder.fromUriString(properties.baseUrl()).path(ODATA + entity).queryParam("$format", "json");
    }

    // An OData string literal: in single quotes, a quote inside doubled
    public static String literal(String value) {
        return "'" + value.replace("'", "''") + "'";
    }
}
