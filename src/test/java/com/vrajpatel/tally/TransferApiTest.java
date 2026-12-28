package com.vrajpatel.tally;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class TransferApiTest extends IntegrationTest {

    @Test
    void movesMoneyBetweenWallets() {
        long alice = walletWith(1000);
        long bob = emptyWallet();

        ResponseEntity<JsonNode> response = post("/transfers", transfer(alice, bob, 400));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(balance(alice)).isEqualTo(600);
        assertThat(balance(bob)).isEqualTo(400);
    }

    @Test
    void splitsOnePaymentAcrossSeveralAccounts() {
        long customer = walletWith(1000);
        long merchant = emptyWallet();
        long fees = createAccount("REVENUE", "CAD", false);

        post(
                "/transfers",
                Map.of(
                        "description",
                        "purchase with fee",
                        "lines",
                        List.of(
                                line(customer, "DEBIT", 1000),
                                line(merchant, "CREDIT", 970),
                                line(fees, "CREDIT", 30))));

        assertThat(balance(customer)).isZero();
        assertThat(balance(merchant)).isEqualTo(970);
        assertThat(balance(fees)).isEqualTo(30);
    }

    @Test
    void rejectsTransfersThatBreakTheRules() {
        long wallet = walletWith(1000);
        long other = emptyWallet();
        long usd = createAccount("LIABILITY", "USD", true);

        assertProblem(
                post("/transfers", transfer(wallet, other, 1001)),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INSUFFICIENT_FUNDS");
        assertProblem(
                post("/transfers", transfer(wallet, usd, 100)),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "CURRENCY_MISMATCH");
        assertProblem(
                post("/transfers", transfer(wallet, 999999, 100)),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INVALID_ACCOUNT");
        assertProblem(
                post(
                        "/transfers",
                        Map.of(
                                "description",
                                "unbalanced",
                                "lines",
                                List.of(line(wallet, "DEBIT", 100), line(other, "CREDIT", 99)))),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "UNBALANCED_ENTRY");
        assertThat(post("/transfers", transfer(wallet, other, 0)).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(balance(wallet)).isEqualTo(1000);
    }

    @Test
    void replayReturnsTheOriginalResultWithoutMovingMoney() {
        long alice = walletWith(1000);
        long bob = emptyWallet();
        String key = UUID.randomUUID().toString();

        ResponseEntity<JsonNode> first = post("/transfers", transfer(alice, bob, 400), key);
        ResponseEntity<JsonNode> retry = post("/transfers", transfer(alice, bob, 400), key);

        assertThat(retry.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(retry.getBody()).isEqualTo(first.getBody());
        assertThat(first.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("false");
        assertThat(retry.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true");
        assertThat(balance(alice)).isEqualTo(600);
    }

    @Test
    void sameKeyWithADifferentBodyIsAConflict() {
        long alice = walletWith(1000);
        long bob = emptyWallet();
        String key = UUID.randomUUID().toString();
        post("/transfers", transfer(alice, bob, 400), key);

        assertProblem(
                post("/transfers", transfer(alice, bob, 500), key),
                HttpStatus.CONFLICT,
                "IDEMPOTENCY_KEY_REUSED");
        assertThat(balance(alice)).isEqualTo(600);
    }

    @Test
    void aFailedTransferCanBeRetriedWithTheSameKey() {
        long alice = emptyWallet();
        long bob = emptyWallet();
        long bank = createAccount("ASSET", "CAD", false);
        String key = UUID.randomUUID().toString();
        post("/transfers", transfer(alice, bob, 400), key);
        post("/transfers", transfer(bank, alice, 400));

        assertThat(post("/transfers", transfer(alice, bob, 400), key).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(balance(bob)).isEqualTo(400);
    }

    @Test
    void idempotencyKeyIsRequired() {
        assertThat(
                        http.postForEntity("/transfers", transfer(1, 2, 100), JsonNode.class)
                                .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertProblem(
                post("/transfers", transfer(1, 2, 100), " "),
                HttpStatus.BAD_REQUEST,
                "INVALID_IDEMPOTENCY_KEY");
    }

    @Test
    void reversalPutsTheMoneyBackOnce() {
        long alice = walletWith(1000);
        long bob = emptyWallet();
        long id = post("/transfers", transfer(alice, bob, 400)).getBody().get("id").asLong();

        ResponseEntity<JsonNode> reversal = post("/transfers/" + id + "/reverse", null);

        assertThat(reversal.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(reversal.getBody().get("reversesId").asLong()).isEqualTo(id);
        assertThat(balance(alice)).isEqualTo(1000);
        assertThat(balance(bob)).isZero();
        assertProblem(
                post("/transfers/" + id + "/reverse", null),
                HttpStatus.CONFLICT,
                "ALREADY_REVERSED");
        assertProblem(post("/transfers/999999/reverse", null), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }
}
