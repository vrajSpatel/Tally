package com.vrajpatel.tally;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** Runs the real app over HTTP. Tests share one database, so each creates its own accounts. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
abstract class IntegrationTest {

    @Autowired TestRestTemplate http;

    ResponseEntity<JsonNode> get(String path) {
        return http.getForEntity(path, JsonNode.class);
    }

    ResponseEntity<JsonNode> post(String path, Object body) {
        return post(path, body, UUID.randomUUID().toString());
    }

    ResponseEntity<JsonNode> post(String path, Object body, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Idempotency-Key", idempotencyKey);
        return http.postForEntity(path, new HttpEntity<>(body, headers), JsonNode.class);
    }

    long createAccount(String type, String currency, boolean wallet) {
        ResponseEntity<JsonNode> response =
                post(
                        "/accounts",
                        Map.of(
                                "name", "test",
                                "type", type,
                                "currency", currency,
                                "wallet", wallet));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody().get("id").asLong();
    }

    long emptyWallet() {
        return createAccount("LIABILITY", "CAD", true);
    }

    long walletWith(long cents) {
        long wallet = emptyWallet();
        long bank = createAccount("ASSET", "CAD", false);
        assertThat(post("/transfers", transfer(bank, wallet, cents)).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        return wallet;
    }

    static Map<String, Object> transfer(long debitAccount, long creditAccount, long cents) {
        return Map.of(
                "description",
                "test transfer",
                "lines",
                List.of(line(debitAccount, "DEBIT", cents), line(creditAccount, "CREDIT", cents)));
    }

    static Map<String, Object> line(long account, String direction, long cents) {
        return Map.of("accountId", account, "direction", direction, "amountCents", cents);
    }

    long balance(long account) {
        return get("/accounts/" + account + "/balance").getBody().get("balanceCents").asLong();
    }

    long available(long account) {
        return get("/accounts/" + account + "/balance").getBody().get("availableCents").asLong();
    }

    void assertProblem(ResponseEntity<JsonNode> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody().get("code").asText()).isEqualTo(code);
    }

    void assertBooksReconcile() {
        JsonNode report = post("/reconciliation", null).getBody();
        assertThat(report.get("passed").asBoolean()).as(report.toString()).isTrue();
    }
}
