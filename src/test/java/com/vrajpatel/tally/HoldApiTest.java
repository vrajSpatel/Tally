package com.vrajpatel.tally;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class HoldApiTest extends IntegrationTest {

    long wallet;
    long merchant;

    @BeforeEach
    void accounts() {
        wallet = walletWith(1000);
        merchant = createAccount("LIABILITY", "CAD", false);
    }

    @Test
    void holdReservesMoneyWithoutMovingIt() {
        assertThat(hold(700).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        assertThat(balance(wallet)).isEqualTo(1000);
        assertThat(available(wallet)).isEqualTo(300);
        assertProblem(
                post("/transfers", transfer(wallet, merchant, 301)),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INSUFFICIENT_FUNDS");
        assertProblem(hold(301), HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_FUNDS");
    }

    @Test
    void fullCaptureSettlesTheHold() {
        long id = hold(1000).getBody().get("id").asLong();

        ResponseEntity<JsonNode> captured = post("/holds/" + id + "/capture", null);

        assertThat(captured.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(captured.getBody().get("status").asText()).isEqualTo("CAPTURED");
        assertThat(balance(wallet)).isZero();
        assertThat(balance(merchant)).isEqualTo(1000);
    }

    @Test
    void partialCaptureReleasesTheRest() {
        long id = hold(700).getBody().get("id").asLong();
        String path = "/holds/" + id + "/capture";

        assertProblem(
                post(path, Map.of("amountCents", 701)),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "CAPTURE_TOO_LARGE");
        post(path, Map.of("amountCents", 500));

        assertThat(balance(merchant)).isEqualTo(500);
        assertThat(available(wallet)).isEqualTo(500);
    }

    @Test
    void voidReleasesTheMoney() {
        long id = hold(700).getBody().get("id").asLong();

        assertThat(post("/holds/" + id + "/void", null).getBody().get("status").asText())
                .isEqualTo("VOIDED");

        assertThat(available(wallet)).isEqualTo(1000);
        assertProblem(
                post("/holds/" + id + "/capture", null), HttpStatus.CONFLICT, "HOLD_NOT_ACTIVE");
        assertProblem(post("/holds/999999/void", null), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    void retriesDoNotRepeatTheWork() {
        String holdKey = UUID.randomUUID().toString();
        long id = hold(400, holdKey).getBody().get("id").asLong();
        assertThat(hold(400, holdKey).getBody().get("id").asLong()).isEqualTo(id);
        assertThat(available(wallet)).isEqualTo(600);

        String captureKey = UUID.randomUUID().toString();
        String path = "/holds/" + id + "/capture";
        JsonNode first = post(path, null, captureKey).getBody();
        assertThat(post(path, null, captureKey).getBody()).isEqualTo(first);
        assertThat(balance(merchant)).isEqualTo(400);
        assertProblem(
                post("/holds/" + id + "/void", null, captureKey),
                HttpStatus.CONFLICT,
                "IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void rejectsAccountsThatCannotBeHeld() {
        long usd = createAccount("LIABILITY", "USD", false);

        assertProblem(
                post("/holds", holdBody(merchant, wallet, 100)),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INVALID_ACCOUNT");
        assertProblem(
                post("/holds", holdBody(wallet, usd, 100)),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "CURRENCY_MISMATCH");
        assertProblem(
                post("/holds", holdBody(wallet, 999999, 100)),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INVALID_ACCOUNT");
    }

    private ResponseEntity<JsonNode> hold(long cents) {
        return hold(cents, UUID.randomUUID().toString());
    }

    private ResponseEntity<JsonNode> hold(long cents, String key) {
        return post("/holds", holdBody(wallet, merchant, cents), key);
    }

    private static Map<String, Object> holdBody(long wallet, long toAccount, long cents) {
        return Map.of(
                "walletId", wallet,
                "toAccountId", toAccount,
                "amountCents", cents,
                "description", "card payment");
    }
}
