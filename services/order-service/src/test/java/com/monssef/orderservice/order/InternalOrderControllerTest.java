package com.monssef.orderservice.order;

import com.monssef.orderservice.auth.JwtService;
import com.monssef.orderservice.common.ResourceNotFoundException;
import com.monssef.orderservice.config.SecurityConfig;
import com.monssef.orderservice.order.dto.OrderSummaryDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(InternalOrderController.class)
@Import(SecurityConfig.class) // @WebMvcTest does not load @Configuration classes
@WithMockUser(username = "payment-service", roles = "SERVICE")
class InternalOrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    @Test
    void findById_shouldReturnSummary() throws Exception {
        when(orderService.findSummary(7L)).thenReturn(summary(OrderStatus.PENDING));

        mockMvc.perform(get("/internal/orders/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.userEmail").value("john@example.com"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.total").value(1999.98));
    }

    @Test
    void findById_shouldReturn404_whenOrderMissing() throws Exception {
        when(orderService.findSummary(99L)).thenThrow(new ResourceNotFoundException("Order", 99L));

        mockMvc.perform(get("/internal/orders/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Order with id 99 not found"));
    }

    private OrderSummaryDTO summary(OrderStatus status) {
        return new OrderSummaryDTO(7L, "john@example.com", status, new BigDecimal("1999.98"));
    }
}
