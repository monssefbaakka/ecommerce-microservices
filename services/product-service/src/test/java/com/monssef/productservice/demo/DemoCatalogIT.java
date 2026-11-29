package com.monssef.productservice.demo;

import com.monssef.productservice.category.CategoryRepository;
import com.monssef.productservice.product.ProductRepository;
import com.monssef.productservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The demo catalog on a real PostgreSQL: it fits the columns and constraints, and only fills an empty catalog
class DemoCatalogIT extends IntegrationTest {

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void shouldFillAnEmptyCatalog_onlyOnce() throws Exception {
        run(true);
        run(true); // a restart

        assertThat(categoryRepository.count()).isEqualTo(5);
        mockMvc.perform(get("/api/products").param("name", "nova x1 pro"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].price").value(899.00))
                .andExpect(jsonPath("$.content[0].stock").value(12));
        mockMvc.perform(get("/api/products"))
                .andExpect(jsonPath("$.page.totalElements").value(20));
    }

    @Test
    void shouldLeaveAnExistingCatalogAlone() throws Exception {
        createCategory(adminToken(), "Books");

        run(true);

        assertThat(categoryRepository.count()).isEqualTo(1);
        assertThat(productRepository.count()).isZero();
    }

    @Test
    void shouldDoNothing_whenNotEnabled() {
        run(false);

        assertThat(categoryRepository.count()).isZero();
    }

    private void run(boolean enabled) {
        transactions.executeWithoutResult(status ->
                new DemoCatalogInitializer(categoryRepository, productRepository, enabled).run(null));
    }
}
