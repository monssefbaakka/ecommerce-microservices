package com.monssef.orderservice.order;

import com.monssef.orderservice.client.ServiceUnavailableException;
import com.monssef.orderservice.product.ProductClient;
import com.monssef.orderservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Reservations without an order, on PostgreSQL: made old by hand, the job called by hand
class ReservationSweeperIT extends IntegrationTest {

    @Autowired
    private ReservationSweeper sweeper;

    private String user;
    private long iphone;

    @BeforeEach
    void setUp() throws Exception {
        iphone = createProduct("iPhone 15", "999.99", 5);
        user = userToken("john@example.com");
        addToCart(user, iphone, 2);
    }

    @Test
    void shouldGiveTheUnitsBack_whenTheAnswerOfTheReservationWasLost() throws Exception {
        loseTheAnswerOfTheReservation();
        assertThat(stockOf(iphone)).isEqualTo(3); // taken, for no order
        makeReservationsOld();

        sweeper.releaseAbandoned();
        sweeper.releaseAbandoned();

        assertThat(stockOf(iphone)).isEqualTo(5);
        assertThat(pendingReservations()).isZero();
    }

    @Test
    void shouldLeaveARecentReservationAlone() throws Exception {
        loseTheAnswerOfTheReservation();

        sweeper.releaseAbandoned(); // its order may still be on its way

        assertThat(pendingReservations()).isEqualTo(1);
        verify(productClient, never()).release(any());
    }

    @Test
    void shouldTryAgainOnTheNextRun_whenProductServiceIsDown() throws Exception {
        loseTheAnswerOfTheReservation();
        makeReservationsOld();
        doThrow(new ServiceUnavailableException("Product service")).when(productClient).release(any());

        sweeper.releaseAbandoned();

        assertThat(pendingReservations()).isEqualTo(1);
    }

    @Test
    void shouldNeverTouchASavedOrder() throws Exception {
        placeOrder(user);
        makeReservationsOld();

        sweeper.releaseAbandoned();

        assertThat(stockOf(iphone)).isEqualTo(3);
    }

    // The sweeper runs while the order is being saved: the order must not be saved without its units
    @Test
    void shouldStopAnOrderItReleasedMeanwhile() throws Exception {
        AtomicBoolean swept = new AtomicBoolean();
        ProductClient fake = mock(ProductClient.class);
        products.answerFor(fake);
        when(productClient.reserve(any(), anyList())).thenAnswer(call -> {
            Object reserved = fake.reserve(call.getArgument(0), call.getArgument(1));
            Thread thread = new Thread(() -> { // another thread: outside of the transaction of the order
                makeReservationsOld();
                sweeper.releaseAbandoned();
                swept.set(true);
            });
            thread.start();
            thread.join(30_000);
            return reserved;
        });

        mockMvc.perform(auth(post("/api/orders"), user)).andExpect(status().isServiceUnavailable());

        assertThat(swept).isTrue();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM orders", Integer.class)).isZero();
        assertThat(stockOf(iphone)).isEqualTo(5);
    }

    // product-service takes the units, but order-service sees a timeout
    private void loseTheAnswerOfTheReservation() throws Exception {
        ProductClient fake = mock(ProductClient.class);
        products.answerFor(fake);
        when(productClient.reserve(any(), anyList())).thenAnswer(call -> {
            fake.reserve(call.getArgument(0), call.getArgument(1));
            throw new ServiceUnavailableException("Product service");
        });
        mockMvc.perform(auth(post("/api/orders"), user)).andExpect(status().isServiceUnavailable());
    }

    private void makeReservationsOld() {
        jdbcTemplate.update("UPDATE pending_reservations SET created_at = now() - interval '1 hour'");
    }

    private int pendingReservations() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM pending_reservations", Integer.class);
    }
}
