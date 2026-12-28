package com.monssef.orderservice.order;

import com.monssef.orderservice.auth.JwtService;
import com.monssef.orderservice.config.SecurityConfig;
import com.monssef.orderservice.common.ResourceNotFoundException;
import com.monssef.orderservice.order.dto.OrderSummaryDTO;
import com.monssef.orderservice.support.Contracts;
import com.monssef.orderservice.support.TestTokens;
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

import java.net.URI;
import java.math.BigDecimal;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * This side of the contracts with payment-service (contracts/http): the request of each contract, sent with a
 * SERVICE token, gets its status and at least the fields of its answer. The services behind are mocks: the routes,
 * the validation and the JSON are what the contract is about.
 */
@WebMvcTest(InternalOrderController.class)
@Import({SecurityConfig.class, JwtService.class}) // real JwtService, not a mock
class InternalOrderContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    static List<Contracts.Http> contracts() {
        return Contracts.answeredBy("order-service");
    }

    @ParameterizedTest
    @MethodSource("contracts")
    void endpoint_shouldAnswerAsInTheContract(Contracts.Http contract) throws Exception {
        switch (contract.name()) {
            case "find-order" -> when(orderService.findSummary(7L)).thenReturn(
                    new OrderSummaryDTO(7L, "john@example.com", OrderStatus.PENDING, new BigDecimal("1999.98")));
            case "find-order-unknown" -> when(orderService.findSummary(99L))
                    .thenThrow(new ResourceNotFoundException("Order", 99L));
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
