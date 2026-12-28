package com.vrajpatel.tally;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class AccountApiTest extends IntegrationTest {

    @Test
    void createsAndReturnsAnAccount() {
        ResponseEntity<JsonNode> created =
                post("/accounts", Map.of("name", "Cash", "type", "ASSET", "currency", "USD"));

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> fetched = get(created.getHeaders().getLocation().toString());
        assertThat(fetched.getBody()).isEqualTo(created.getBody());
        assertThat(balance(created.getBody().get("id").asLong())).isZero();
    }

    @Test
    void rejectsInvalidAccounts() {
        ResponseEntity<JsonNode> blankName =
                post("/accounts", Map.of("name", " ", "type", "ASSET", "currency", "CAD"));
        assertThat(blankName.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(blankName.getBody().get("errors").get(0).asText())
                .isEqualTo("name must not be blank");

        assertThat(
                        post("/accounts", Map.of("name", "a", "type", "ASSET", "currency", "EUR"))
                                .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        assertProblem(
                post(
                        "/accounts",
                        Map.of("name", "a", "type", "ASSET", "currency", "CAD", "wallet", true)),
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INVALID_ACCOUNT");
    }

    @Test
    void unknownAccountIsNotFound() {
        assertProblem(get("/accounts/999999"), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertProblem(get("/accounts/999999/balance"), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertProblem(get("/accounts/999999/entries"), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    void pagesThroughEntriesNewestFirst() {
        long wallet = emptyWallet();
        long bank = createAccount("ASSET", "CAD", false);
        for (int cents = 1; cents <= 5; cents++) {
            post("/transfers", transfer(bank, wallet, cents));
        }
        String path = "/accounts/" + wallet + "/entries?limit=3";

        JsonNode first = get(path).getBody();
        JsonNode second = get(path + "&before=" + first.get("nextBefore").asLong()).getBody();

        assertThat(first.get("entries").findValuesAsText("amountCents"))
                .containsExactly("5", "4", "3");
        assertThat(second.get("entries").findValuesAsText("amountCents")).containsExactly("2", "1");
        assertThat(second.get("nextBefore").isNull()).isTrue();
        assertThat(get("/accounts/" + wallet + "/entries?limit=101").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
