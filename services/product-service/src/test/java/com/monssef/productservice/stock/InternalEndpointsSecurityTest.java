package com.monssef.productservice.stock;

import com.monssef.productservice.auth.JwtService;
import com.monssef.productservice.config.SecurityConfig;
import com.monssef.productservice.product.InternalProductController;
import com.monssef.productservice.product.ProductService;
import com.monssef.productservice.product.dto.ProductDTO;
import com.monssef.productservice.stock.dto.ReservedItem;
import com.monssef.productservice.support.TestTokens;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The /internal endpoints with real signed JWTs: only the SERVICE role of order-service gets in,
 * a USER or even an ADMIN account cannot change the stock without placing an order.
 */
@WebMvcTest({StockController.class, InternalProductController.class})
@Import({SecurityConfig.class, JwtService.class}) // real JwtService, not a mock
@TestPropertySource(properties = {"jwt.public-key=" + TestTokens.PUBLIC_KEY,
        "jwt.service-secret=" + TestTokens.SERVICE_SECRET})
class InternalEndpointsSecurityTest {

    private static final UUID ID = UUID.fromString("7b0f3f3e-6b7c-4a55-9b5e-0f6f4c0f1a11");
    private static final String RESERVATION = """
            {"reservationId": "%s", "items": [{"productId": 1, "quantity": 2}]}""".formatted(ID);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StockService stockService;

    @MockitoBean
    private ProductService productService;

    @Test
    void reserve_shouldReturnReservedItems_whenServiceToken() throws Exception {
        when(stockService.reserve(eq(ID), any())).thenReturn(List.of(
                new ReservedItem(1L, "iPhone 15", new BigDecimal("999.99"), 2)));

        reserve(RESERVATION, token("SERVICE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].productId").value(1))
                .andExpect(jsonPath("$[0].name").value("iPhone 15"))
                .andExpect(jsonPath("$[0].price").value(999.99))
                .andExpect(jsonPath("$[0].quantity").value(2));
    }

    @Test
    void reserve_shouldReturn403_whenUserOrAdminToken() throws Exception {
        reserve(RESERVATION, token("USER")).andExpect(status().isForbidden());
        reserve(RESERVATION, token("ADMIN")).andExpect(status().isForbidden());

        verifyNoInteractions(stockService);
    }

    // auth-service never signs the role SERVICE: a user token that says so is refused, the request stays anonymous
    @Test
    void reserve_shouldReturn401_whenAUserTokenClaimsTheServiceRole() throws Exception {
        String token = Jwts.builder()
                .subject("order-service")
                .claim("role", "SERVICE")
                .expiration(Date.from(Instant.now().plus(Duration.ofMinutes(5))))
                .signWith(TestTokens.privateKey(), Jwts.SIG.RS256)
                .compact();

        reserve(RESERVATION, "Bearer " + token).andExpect(status().isUnauthorized());

        verifyNoInteractions(stockService);
    }

    @Test
    void reserve_shouldReturn401_whenTheServiceTokenIsSignedWithAnotherSecret() throws Exception {
        String token = TestTokens.hmac("b3RoZXItc2VjcmV0LW90aGVyLXNlY3JldC1vdGhlci0xMjM=",
                "order-service", "SERVICE", Duration.ofMinutes(5));

        reserve(RESERVATION, "Bearer " + token).andExpect(status().isUnauthorized());

        verifyNoInteractions(stockService);
    }

    @Test
    void reserve_shouldReturn401_whenAnonymous() throws Exception {
        mockMvc.perform(post("/internal/stock/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(RESERVATION))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(stockService);
    }

    @Test
    void reserve_shouldReturn400_whenNoIdNoItemsOrQuantityZero() throws Exception {
        reserve("{\"items\": [{\"productId\": 1, \"quantity\": 2}]}", token("SERVICE"))
                .andExpect(status().isBadRequest()); // no reservation id
        reserve("{\"reservationId\": \"%s\", \"items\": []}".formatted(ID), token("SERVICE"))
                .andExpect(status().isBadRequest());
        reserve("{\"reservationId\": \"%s\", \"items\": [{\"productId\": 1, \"quantity\": 0}]}".formatted(ID), token("SERVICE"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(stockService);
    }

    @Test
    void release_shouldReturn204_whenServiceToken() throws Exception {
        mockMvc.perform(post("/internal/stock/releases")
                        .header(HttpHeaders.AUTHORIZATION, token("SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON).content(RESERVATION))
                .andExpect(status().isNoContent());

        verify(stockService).release(ID);
    }

    @Test
    void findProducts_shouldReturnTheList_whenServiceToken() throws Exception {
        when(productService.findAllById(List.of(1L, 2L))).thenReturn(List.of(
                new ProductDTO(1L, "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, 5, Instant.now())));

        mockMvc.perform(get("/internal/products").param("ids", "1,2")
                        .header(HttpHeaders.AUTHORIZATION, token("SERVICE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].stock").value(5));
    }

    @Test
    void findProducts_shouldReturn403_whenUserToken() throws Exception {
        mockMvc.perform(get("/internal/products").param("ids", "1")
                        .header(HttpHeaders.AUTHORIZATION, token("USER")))
                .andExpect(status().isForbidden());
    }

    private ResultActions reserve(String body, String authorization) throws Exception {
        return mockMvc.perform(post("/internal/stock/reservations")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String token(String role) {
        return "Bearer " + TestTokens.create("order-service", role);
    }
}
