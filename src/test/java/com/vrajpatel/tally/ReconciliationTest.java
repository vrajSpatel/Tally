package com.vrajpatel.tally;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.vrajpatel.tally.reconciliation.Mismatch;
import com.vrajpatel.tally.reconciliation.ReconciliationReport;
import com.vrajpatel.tally.reconciliation.ReconciliationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

class ReconciliationTest extends IntegrationTest {

    @Autowired ReconciliationService reconciliation;
    @Autowired JdbcClient jdbc;

    @Test
    void healthyBooksPassAndTheReportIsStored() {
        walletWith(1000);

        var report = post("/reconciliation", null);

        assertThat(report.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(report.getBody().get("passed").asBoolean()).isTrue();
        assertThat(report.getBody().get("entriesChecked").asLong()).isPositive();
        JsonNode latest = get("/reconciliation/latest").getBody();
        assertThat(latest).isEqualTo(report.getBody());
    }

    // The next two tests damage the data on purpose. @Transactional rolls it back afterwards.

    @Test
    @Transactional
    void findsWrongCachedAmounts() {
        long account = insertAccount();
        jdbc.sql("INSERT INTO account_balances VALUES (?, 5, 7)").param(account).update();

        ReconciliationReport report = reconciliation.run();

        assertThat(report.passed()).isFalse();
        assertThat(report.mismatches())
                .containsExactlyInAnyOrder(
                        new Mismatch(
                                "CACHED_BALANCE",
                                "account " + account + ": cached 5, entries say 0"),
                        new Mismatch(
                                "HELD_AMOUNT",
                                "account " + account + ": cached hold 7, active holds say 0"));
    }

    @Test
    @Transactional
    void findsUnbalancedEntriesAndNegativeWallets() {
        // Turns triggers off, which is the only way to get an unbalanced entry in.
        jdbc.sql("SET LOCAL session_replication_role = replica").update();
        long account = insertAccount();
        jdbc.sql("INSERT INTO account_balances VALUES (?, -100, 0)").param(account).update();
        long entry =
                jdbc.sql(
                                """
                                INSERT INTO journal_entries (currency, description, created_at)
                                VALUES ('CAD', 'bad', now()) RETURNING id
                                """)
                        .query(Long.class)
                        .single();
        jdbc.sql(
                        """
                        INSERT INTO journal_lines
                            (entry_id, line_no, account_id, currency, direction, amount_cents)
                        VALUES (?, 0, ?, 'CAD', 'DEBIT', 100)
                        """)
                .params(entry, account)
                .update();

        assertThat(reconciliation.run().mismatches())
                .containsExactlyInAnyOrder(
                        new Mismatch("ENTRY_BALANCED", "entry " + entry + " is off by 100 cents"),
                        new Mismatch(
                                "CURRENCY_TOTALS", "CAD debits and credits differ by 100 cents"),
                        new Mismatch("NEGATIVE_WALLET", "wallet " + account + " is at -100 cents"));
    }

    private long insertAccount() {
        return jdbc.sql(
                        """
                        INSERT INTO accounts (name, type, currency, wallet, created_at)
                        VALUES ('broken', 'LIABILITY', 'CAD', TRUE, now()) RETURNING id
                        """)
                .query(Long.class)
                .single();
    }
}
