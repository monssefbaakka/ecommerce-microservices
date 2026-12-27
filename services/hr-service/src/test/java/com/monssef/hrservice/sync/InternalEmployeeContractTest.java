package com.monssef.hrservice.sync;

import com.monssef.hrservice.auth.JwtService;
import com.monssef.hrservice.config.SecurityConfig;
import com.monssef.hrservice.sync.dto.EmployeeSyncRequest;
import com.monssef.hrservice.sync.dto.EmployeeSyncResult;
import com.monssef.hrservice.support.Contracts;
import com.monssef.hrservice.support.TestTokens;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * This side of the contracts with hr-sync-service (contracts/http): the request of each contract, sent with a
 * SERVICE token, gets its status and at least the fields of its answer. The services behind are mocks: the routes,
 * the validation and the JSON are what the contract is about.
 */
@WebMvcTest(InternalEmployeeController.class)
@Import({SecurityConfig.class, JwtService.class}) // real JwtService, not a mock
class InternalEmployeeContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EmployeeSyncService service;

    static List<Contracts.Http> contracts() {
        return Contracts.answeredBy("hr-service");
    }

    @ParameterizedTest
    @MethodSource("contracts")
    void endpoint_shouldAnswerAsInTheContract(Contracts.Http contract) throws Exception {
        // Every field of the request, read as hr-sync-service meant it: another value gets no answer from the mock
        EmployeeSyncRequest salma = EmployeeSyncRequest.builder()
                .firstName("Salma").lastName("Idrissi").email("salma.idrissi@example.com")
                .hireDate(LocalDate.of(2024, 3, 1)).departmentCode("FIN").departmentName("Finance")
                .positionTitle("Comptable").managerNumber("E001").build();
        switch (contract.name()) {
            case "upsert-employee" -> when(service.upsert("E002", salma))
                    .thenReturn(new EmployeeSyncResult(12L, "E002", SyncOutcome.CREATED));
            case "upsert-employee-unknown-manager" -> when(service.upsert("E002", salma))
                    .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Manager E001 is not known yet"));
            default -> throw new AssertionError("No test for the contract " + contract);
        }

        MockHttpServletRequestBuilder request = request(HttpMethod.valueOf(contract.method()), URI.create(contract.url()))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokens.create(contract.consumer(), "SERVICE"));
        if (contract.requestBody() != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(contract.requestBody());
        }
        ResultActions answer = mockMvc.perform(request).andExpect(status().is(contract.status()));
        if (contract.responseBody() != null) {
            answer.andExpect(content().json(contract.responseBody())); // lenient: other fields are allowed
        }
    }
}
