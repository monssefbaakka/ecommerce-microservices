package com.monssef.productservice.stock;

import com.monssef.productservice.auth.JwtService;
import com.monssef.productservice.config.SecurityConfig;
import com.monssef.productservice.product.InternalProductController;
import com.monssef.productservice.product.ProductService;
import com.monssef.productservice.product.dto.ProductDTO;
import com.monssef.productservice.stock.dto.ReservedItem;
import com.monssef.productservice.stock.dto.StockLine;
import com.monssef.productservice.support.Contracts;
import com.monssef.productservice.support.TestTokens;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * This side of the contracts with order-service (contracts/http): the request of each contract, sent with a
 * SERVICE token, gets its status and at least the fields of its answer. The services behind are mocks: the routes,
 * the validation and the JSON are what the contract is about.
 */
@WebMvcTest({StockController.class, InternalProductController.class})
@Import({SecurityConfig.class, JwtService.class}) // real JwtService, not a mock
class InternalEndpointsContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StockService stockService;

    @MockitoBean
    private ProductService productService;

    static List<Contracts.Http> contracts() {
        return Contracts.answeredBy("product-service");
    }

    @ParameterizedTest
    @MethodSource("contracts")
    void endpoint_shouldAnswerAsInTheContract(Contracts.Http contract) throws Exception {
        UUID reservation = UUID.fromString("7b0f3f3e-6b7c-4a55-9b5e-0f6f4c0f1a11");
        List<StockLine> lines = List.of(new StockLine(1L, 2));
        switch (contract.name()) {
            case "find-products" -> when(productService.findAllById(List.of(1L, 2L))).thenReturn(List.of(
                    new ProductDTO(1L, "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, 10, Instant.now()),
                    new ProductDTO(2L, "Case", null, new BigDecimal("19.90"), 1L, 0, Instant.now())));
            case "reserve-stock" -> when(stockService.reserve(reservation, lines)).thenReturn(List.of(
                    new ReservedItem(1L, "iPhone 15", new BigDecimal("999.99"), 2)));
            case "reserve-stock-insufficient" -> when(stockService.reserve(reservation, lines)).thenThrow(
                    new ResponseStatusException(HttpStatus.CONFLICT, "Not enough stock for product 1 (iPhone 15): 1 left"));
            case "release-stock" -> { } // nothing to answer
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
