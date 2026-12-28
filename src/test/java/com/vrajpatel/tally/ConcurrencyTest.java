package com.vrajpatel.tally;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class ConcurrencyTest extends IntegrationTest {

    @Test
    void fiftyThreadsCannotOverdrawAWallet() throws Exception {
        long wallet = walletWith(1000);
        long shop = createAccount("REVENUE", "CAD", false);

        List<ResponseEntity<JsonNode>> responses =
                inParallel(50, i -> post("/transfers", transfer(wallet, shop, 100)));

        assertThat(withStatus(responses, HttpStatus.CREATED)).isEqualTo(10);
        assertThat(withStatus(responses, HttpStatus.UNPROCESSABLE_ENTITY)).isEqualTo(40);
        assertThat(balance(wallet)).isZero();
        assertThat(balance(shop)).isEqualTo(1000);
        assertBooksReconcile();
    }

    @Test
    void transfersInOppositeDirectionsDoNotDeadlock() throws Exception {
        long alice = walletWith(10_000);
        long bob = walletWith(10_000);

        List<ResponseEntity<JsonNode>> responses =
                inParallel(
                        50,
                        i ->
                                post(
                                        "/transfers",
                                        i % 2 == 0
                                                ? transfer(alice, bob, 100)
                                                : transfer(bob, alice, 100)));

        assertThat(withStatus(responses, HttpStatus.CREATED)).isEqualTo(50);
        assertThat(balance(alice)).isEqualTo(10_000);
        assertThat(balance(bob)).isEqualTo(10_000);
        assertBooksReconcile();
    }

    @Test
    void retriesSentAtTheSameMomentPostOnce() throws Exception {
        long wallet = walletWith(1000);
        long shop = createAccount("REVENUE", "CAD", false);
        String key = UUID.randomUUID().toString();

        List<ResponseEntity<JsonNode>> responses =
                inParallel(20, i -> post("/transfers", transfer(wallet, shop, 100), key));

        assertThat(withStatus(responses, HttpStatus.CREATED)).isEqualTo(20);
        assertThat(responses)
                .extracting(r -> r.getBody().get("id").asLong())
                .containsOnly(responses.getFirst().getBody().get("id").asLong());
        assertThat(balance(wallet)).isEqualTo(900);
    }

    @Test
    void aHoldIsCapturedOrVoidedButNeverBoth() throws Exception {
        long wallet = walletWith(1000);
        long shop = createAccount("REVENUE", "CAD", false);
        String hold =
                "/holds/"
                        + post(
                                        "/holds",
                                        Map.of(
                                                "walletId",
                                                wallet,
                                                "toAccountId",
                                                shop,
                                                "amountCents",
                                                1000,
                                                "description",
                                                "race"))
                                .getBody()
                                .get("id")
                                .asLong();

        List<ResponseEntity<JsonNode>> responses =
                inParallel(20, i -> post(hold + (i % 2 == 0 ? "/capture" : "/void"), null));

        assertThat(withStatus(responses, HttpStatus.OK)).isEqualTo(1);
        assertThat(withStatus(responses, HttpStatus.CONFLICT)).isEqualTo(19);
        assertThat(balance(wallet) + balance(shop)).isEqualTo(1000);
        assertBooksReconcile();
    }

    /** Starts one thread per request and releases them all at once. */
    private static <T> List<T> inParallel(int threads, IntFunction<T> request) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                int index = i;
                futures.add(
                        pool.submit(() -> {
                            start.await();
                            return request.apply(index);
                        }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    private static long withStatus(List<ResponseEntity<JsonNode>> responses, HttpStatus status) {
        return responses.stream().filter(r -> r.getStatusCode() == status).count();
    }
}
