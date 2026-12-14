package com.monssef.orderservice.product;

import com.monssef.orderservice.support.IntegrationTest;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * product-service hangs while more users than there are database connections wait for it. None of them may hold
 * a connection meanwhile: otherwise the pool is empty, and even the requests that do not need product-service
 * (the order history) wait, then fail.
 */
class SlowProductServiceIT extends IntegrationTest {

    @Autowired
    private HikariDataSource dataSource;

    private final CountDownLatch answer = new CountDownLatch(1);

    private int users;
    private CountDownLatch waiting;
    private ExecutorService executor;
    private ProductClient fake;
    private long iphone;

    @BeforeEach
    void setUp() {
        users = dataSource.getMaximumPoolSize() + 2;
        waiting = new CountDownLatch(users);
        executor = Executors.newFixedThreadPool(users);
        iphone = createProduct("iPhone 15", "999.99", 1000);
        fake = mock(ProductClient.class);
        products.answerFor(fake);
    }

    @AfterEach
    void tearDown() throws Exception {
        answer.countDown();
        executor.shutdownNow();
        assertThat(executor.awaitTermination(40, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void ordersBeingPlaced_shouldHoldNoConnection() throws Exception {
        fillTheCarts();
        doAnswer(call -> {
            hang();
            return fake.reserve(call.getArgument(0), call.getArgument(1));
        }).when(productClient).reserve(any(), anyList());

        List<Future<Integer>> orders = sendForEachUser(user -> post("/api/orders"));

        assertTheDatabaseIsFree();
        answer.countDown();
        assertThat(statuses(orders)).hasSize(users).containsOnly(201);
        assertThat(stockOf(iphone)).isEqualTo(1000 - users);
    }

    @Test
    void cartsBeingShown_shouldHoldNoConnection() throws Exception {
        fillTheCarts();
        doAnswer(call -> {
            hang();
            return fake.findAllOrLastKnown(call.getArgument(0));
        }).when(productClient).findAllOrLastKnown(anyCollection());

        List<Future<Integer>> carts = sendForEachUser(user -> get("/api/cart"));

        assertTheDatabaseIsFree();
        answer.countDown();
        assertThat(statuses(carts)).hasSize(users).containsOnly(200);
    }

    private void hang() throws InterruptedException {
        waiting.countDown();
        assertThat(answer.await(30, TimeUnit.SECONDS)).isTrue();
    }

    private void fillTheCarts() throws Exception {
        for (int i = 0; i < users; i++) {
            addToCart(tokenOf(i), iphone, 1);
        }
    }

    // Every user is waiting for product-service, and a request that only needs the database is answered
    private void assertTheDatabaseIsFree() throws Exception {
        assertThat(waiting.await(10, TimeUnit.SECONDS))
                .as("every request reaches product-service, %d still wait for a connection", waiting.getCount())
                .isTrue();
        assertThat(dataSource.getHikariPoolMXBean().getActiveConnections()).isZero();
        mockMvc.perform(auth(get("/api/orders"), tokenOf(0))).andExpect(status().isOk());
    }

    private List<Future<Integer>> sendForEachUser(IntFunction<MockHttpServletRequestBuilder> request) {
        List<Future<Integer>> answers = new ArrayList<>();
        for (int i = 0; i < users; i++) {
            int user = i;
            answers.add(executor.submit(() -> mockMvc.perform(auth(request.apply(user), tokenOf(user)))
                    .andReturn().getResponse().getStatus()));
        }
        return answers;
    }

    private static List<Integer> statuses(List<Future<Integer>> answers) throws Exception {
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> answer : answers) {
            statuses.add(answer.get(30, TimeUnit.SECONDS));
        }
        return statuses;
    }

    private String tokenOf(int user) {
        return userToken("user" + user + "@example.com");
    }
}
