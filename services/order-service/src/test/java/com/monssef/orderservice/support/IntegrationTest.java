package com.monssef.orderservice.support;

import com.monssef.orderservice.order.OrderService;
import com.monssef.orderservice.order.PaymentSucceeded;
import com.monssef.orderservice.product.ProductClient;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base class of the integration tests: the whole service (security, JPA, Flyway schema)
 * on a real PostgreSQL, called through MockMvc. No Eureka server in the tests: registration is off.
 * product-service is not started: the ProductClient is a mock answered by an in-memory
 * FakeProductService. The accounts live in auth-service: a signed token is all this service sees.
 * Skipped, not failed, without Docker.
 */
@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected OrderService orderService;

    @MockitoBean
    protected ProductClient productClient;

    protected FakeProductService products;

    @Value("${jwt.secret}")
    private String jwtSecret;

    // Each test starts from empty tables and an empty catalog: tests never depend on the order they run in
    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE order_items, orders, cart_items, carts, pending_reservations, outbox_events, "
                + "processed_events RESTART IDENTITY CASCADE");
        products = new FakeProductService();
        products.answerFor(productClient); // the mock is reset after each test
    }

    // A token signed like auth-service does
    protected String userToken(String email) {
        return token(email, "USER");
    }

    protected String token(String email, String role) {
        return "Bearer " + TestTokens.create(jwtSecret, email, role, Duration.ofHours(1));
    }

    protected String adminToken() {
        return token("admin@example.com", "ADMIN");
    }

    protected long createProduct(String name, String price, int stock) {
        return products.create(name, price, stock);
    }

    protected void updateProduct(long id, String name, String price, int stock) {
        products.update(id, name, price, stock);
    }

    protected void addToCart(String token, long productId, int quantity) throws Exception {
        mockMvc.perform(auth(json(post("/api/cart/items"), Map.of("productId", productId, "quantity", quantity)), token))
                .andExpect(status().isOk());
    }

    protected long placeOrder(String token) throws Exception {
        MvcResult result = mockMvc.perform(auth(post("/api/orders"), token))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }

    // What the event payment.succeeded does (received from RabbitMQ in PaymentSucceededListenerIT)
    protected void payOrder(long orderId, long paymentId) {
        BigDecimal total = jdbcTemplate.queryForObject("SELECT total FROM orders WHERE id = ?", BigDecimal.class, orderId);
        orderService.applyPayment(new PaymentSucceeded(paymentId, orderId, total));
    }

    // The events written for the other services, oldest first
    protected List<String> outboxTypes() {
        return jdbcTemplate.queryForList("SELECT type FROM outbox_events ORDER BY seq", String.class);
    }

    protected JsonNode lastEvent(String type) {
        return objectMapper.readTree(jdbcTemplate.queryForObject(
                "SELECT payload FROM outbox_events WHERE type = ? ORDER BY seq DESC LIMIT 1", String.class, type));
    }

    protected int stockOf(long productId) {
        return products.stockOf(productId);
    }

    protected MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, Object body)
            throws Exception {
        return request.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    protected MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, token);
    }

    protected JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
