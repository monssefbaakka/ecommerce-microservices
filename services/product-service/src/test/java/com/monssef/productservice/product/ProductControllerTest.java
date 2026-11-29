package com.monssef.productservice.product;

import com.monssef.productservice.auth.JwtService;
import com.monssef.productservice.config.SecurityConfig;
import com.monssef.productservice.product.dto.ProductDTO;
import com.monssef.productservice.product.dto.ProductRequest;
import com.monssef.productservice.product.dto.ProductUpdateRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ProductController.class)
@Import(SecurityConfig.class) // @WebMvcTest does not load @Configuration classes
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProductService productService;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    @Test
    void findAll_shouldReturnPaginatedProducts() throws Exception {
        ProductDTO dto = new ProductDTO(
                1L, "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, 10, Instant.now());
        Page<ProductDTO> page = new PageImpl<>(List.of(dto), PageRequest.of(0, 10), 1);
        when(productService.findAll(any(), any(), any())).thenReturn(page);

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].name").value("iPhone 15"))
                .andExpect(jsonPath("$.page.totalElements").value(1)); // PageSerializationMode.VIA_DTO

        verify(productService).findAll(isNull(), isNull(), any());
    }

    @Test
    void findById_shouldReturnProduct_whenExists() throws Exception {
        ProductDTO dto = new ProductDTO(
                1L, "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, 10, Instant.now());
        when(productService.findById(1L)).thenReturn(dto);

        mockMvc.perform(get("/api/products/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("iPhone 15"));

        verify(productService).findById(1L);
    }

    @Test
    void findById_shouldReturn404_whenNotFound() throws Exception {
        when(productService.findById(999L))
                .thenThrow(new com.monssef.productservice.common.ResourceNotFoundException("Product", 999L));

        mockMvc.perform(get("/api/products/999"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "ADMIN") // write endpoints are ADMIN only
    void create_shouldReturn201_whenValid() throws Exception {
        ProductRequest request = new ProductRequest(
                "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, 10);
        ProductDTO dto = new ProductDTO(
                1L, "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, 10, Instant.now());
        when(productService.create(any(ProductRequest.class))).thenReturn(dto);

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("iPhone 15"))
                .andExpect(jsonPath("$.price").value(999.99))
                .andExpect(jsonPath("$.stock").value(10));

        verify(productService).create(any(ProductRequest.class));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void create_shouldReturn400_whenStockMissing() throws Exception {
        ProductRequest request = new ProductRequest(
                "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, null);

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("stock"));

        verifyNoInteractions(productService);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void create_shouldReturn400_whenStockNegative() throws Exception {
        ProductRequest request = new ProductRequest(
                "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, -1);

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("stock"));

        verifyNoInteractions(productService);
    }

    @Test
    @WithMockUser(roles = "ADMIN") // write endpoints are ADMIN only
    void create_shouldReturn400_whenBlankName() throws Exception {
        ProductRequest request = new ProductRequest(
                "", "description", new BigDecimal("10.00"), 1L, 10);

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = "ADMIN") // write endpoints are ADMIN only
    void create_shouldReturn400_whenPriceIsZero() throws Exception {
        ProductRequest request = new ProductRequest(
                "Free phone", "description", BigDecimal.ZERO, 1L, 10);

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = "ADMIN") // write endpoints are ADMIN only
    void update_shouldReturnUpdatedProduct_whenValid() throws Exception {
        ProductUpdateRequest request = new ProductUpdateRequest(
                "iPhone 15", "256 GB", new BigDecimal("1099.99"), 1L, null);
        ProductDTO dto = new ProductDTO(
                1L, "iPhone 15", "256 GB", new BigDecimal("1099.99"), 1L, 10, Instant.now());
        when(productService.update(eq(1L), any(ProductUpdateRequest.class))).thenReturn(dto);

        mockMvc.perform(put("/api/products/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("iPhone 15"))
                .andExpect(jsonPath("$.price").value(1099.99));

        verify(productService).update(eq(1L), any(ProductUpdateRequest.class));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void update_shouldReturn400_whenStockSent() throws Exception {
        ProductRequest request = new ProductRequest(
                "iPhone 15", "256 GB", new BigDecimal("1099.99"), 1L, 10);

        mockMvc.perform(put("/api/products/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("stock"))
                .andExpect(jsonPath("$.errors[0].message")
                        .value("Le stock se modifie avec POST /api/products/{id}/stock-adjustments"));

        verifyNoInteractions(productService);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adjustStock_shouldReturnTheProduct() throws Exception {
        ProductDTO dto = new ProductDTO(
                1L, "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, 7, Instant.now());
        when(productService.adjustStock(1L, -3)).thenReturn(dto);

        mockMvc.perform(post("/api/products/1/stock-adjustments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"delta\": -3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(7));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adjustStock_shouldReturn400_whenDeltaMissing() throws Exception {
        mockMvc.perform(post("/api/products/1/stock-adjustments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("delta"));

        verifyNoInteractions(productService);
    }

    @Test
    @WithMockUser(roles = "USER")
    void adjustStock_shouldReturn403_whenUserRole() throws Exception {
        mockMvc.perform(post("/api/products/1/stock-adjustments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"delta\": 5}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(productService);
    }

    @Test
    @WithMockUser(roles = "ADMIN") // write endpoints are ADMIN only
    void delete_shouldReturn204() throws Exception {
        doNothing().when(productService).delete(1L);

        mockMvc.perform(delete("/api/products/1"))
                .andExpect(status().isNoContent());

        verify(productService).delete(1L);
    }

    @Test
    void create_shouldReturn401_whenAnonymous() throws Exception {
        ProductRequest request = new ProductRequest(
                "iPhone 15", "128 GB", new BigDecimal("999.99"), 1L, 10);

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.path").value("/api/products"));

        verifyNoInteractions(productService);
    }

    @Test
    @WithMockUser(roles = "USER")
    void delete_shouldReturn403_whenUserRole() throws Exception {
        mockMvc.perform(delete("/api/products/1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verifyNoInteractions(productService);
    }
}
