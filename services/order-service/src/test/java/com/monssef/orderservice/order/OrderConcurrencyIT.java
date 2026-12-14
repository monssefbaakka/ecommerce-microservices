package com.monssef.orderservice.order;

import com.monssef.orderservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Orders placed at the same time, each in its own thread and transaction.
 * product-service decides who gets the last unit (its own row locks, tested in its StockIT):
 * here the losers must get its 409 and leave no order behind, and the cart lock of OrderPlacement
 * must stop a double click from ordering the same cart twice, and give back the units of the second click.
 */
class OrderConcurrencyIT extends IntegrationTest {

    private static final int BUYERS = 5;

    @Autowired
    private OrderPlacement orderPlacement;

    @Test
    void lastUnit_shouldBeSoldOnlyOnce() throws Exception {
        long iphone = createProduct("iPhone 15", "999.99", 1);
        List<String> emails = new ArrayList<>();
        for (int i = 0; i < BUYERS; i++) {
            String email = "buyer" + i + "@example.com";
            addToCart(userToken(email), iphone, 1); // every cart wants the last unit
            emails.add(email);
        }

        List<Throwable> failures = placeAtTheSameTime(emails);

        assertThat(failures).hasSize(BUYERS - 1).allSatisfy(ex -> assertThat(ex)
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT));
        assertThat(stockOf(iphone)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM orders", Integer.class)).isEqualTo(1);
    }

    @Test
    void sameCart_shouldBeOrderedOnlyOnce() throws Exception {
        long iphone = createProduct("iPhone 15", "999.99", 10);
        addToCart(userToken("john@example.com"), iphone, 2);

        // a double click on "order": both may reserve the units, but the second one to lock the cart finds it
        // empty, and its units go back
        List<Throwable> failures = placeAtTheSameTime(List.of("john@example.com", "john@example.com"));

        assertThat(failures).singleElement()
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(stockOf(iphone)).isEqualTo(8);
    }

    // Starts every order together and returns the exceptions of the ones that failed
    private List<Throwable> placeAtTheSameTime(List<String> emails) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(emails.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (String email : emails) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return orderPlacement.placeOrder(email);
                }));
            }
            start.countDown();
            List<Throwable> failures = new ArrayList<>();
            for (Future<?> future : futures) {
                try {
                    future.get(30, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    failures.add(e.getCause());
                }
            }
            return failures;
        } finally {
            executor.shutdownNow();
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                fail("order threads did not stop");
            }
        }
    }
}
