package com.monssef.orderservice.order;

import com.monssef.orderservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The expiry job on PostgreSQL: orders made old by moving created_at back, the job called by hand
// (it never fires by itself in the tests, see src/test/resources/config/application.yml)
class PendingOrderExpiryIT extends IntegrationTest {

    @Autowired
    private PendingOrderExpiry job;

    private String user;
    private long iphone;

    @BeforeEach
    void setUp() {
        iphone = createProduct("iPhone 15", "999.99", 10);
        user = userToken("john@example.com");
    }

    @Test
    void shouldCancelUnpaidOrdersOlderThanTheTimeoutAndAskForTheirStockBack() throws Exception {
        long old = orderOf(2, "1 hour");
        long recent = orderOf(1, "5 minutes");
        assertThat(stockOf(iphone)).isEqualTo(7);

        job.cancelExpiredOrders();

        assertThat(statusOf(old)).isEqualTo("CANCELLED");
        assertThat(statusOf(recent)).isEqualTo("PENDING"); // still time to pay it
        // the event that makes product-service give the units back
        assertThat(outboxTypes()).containsExactly("order.placed", "order.placed", "order.cancelled");
        JsonNode event = lastEvent("order.cancelled");
        assertThat(event.get("orderId").asLong()).isEqualTo(old);
        assertThat(event.get("reason").asString()).isEqualTo("EXPIRED");
        assertThat(event.get("reservationId").asString()).isEqualTo(jdbcTemplate.queryForObject(
                "SELECT reservation_id::text FROM orders WHERE id = ?", String.class, old));
    }

    @Test
    void shouldLeavePaidOrdersAlone() throws Exception {
        long paid = orderOf(2, "1 hour");
        payOrder(paid, 1);

        job.cancelExpiredOrders();

        assertThat(statusOf(paid)).isEqualTo("PAID");
        assertThat(outboxTypes()).doesNotContain("order.cancelled"); // a paid order keeps its units
    }

    // An order of `quantity` iPhones, placed `age` ago (a PostgreSQL interval)
    private long orderOf(int quantity, String age) throws Exception {
        addToCart(user, iphone, quantity);
        long id = placeOrder(user);
        jdbcTemplate.update("UPDATE orders SET created_at = now() - ?::interval WHERE id = ?", age, id);
        return id;
    }

    private String statusOf(long orderId) {
        return jdbcTemplate.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId);
    }
}
