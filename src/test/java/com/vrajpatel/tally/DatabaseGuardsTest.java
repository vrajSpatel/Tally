package com.vrajpatel.tally;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Goes around the Java code to prove PostgreSQL rejects bad data by itself. */
class DatabaseGuardsTest extends IntegrationTest {

    @Autowired JdbcClient jdbc;

    @Test
    void rejectsAnUnbalancedEntry() {
        long wallet = emptyWallet();

        assertThatThrownBy(() ->
                        jdbc.sql(
                                        """
                                        WITH entry AS (
                                            INSERT INTO journal_entries (currency, description, created_at)
                                            VALUES ('CAD', 'bad', now()) RETURNING id
                                        )
                                        INSERT INTO journal_lines
                                            (entry_id, line_no, account_id, currency, direction, amount_cents)
                                        SELECT id, 0, ?, 'CAD', 'CREDIT', 100 FROM entry
                                        """)
                                .param(wallet)
                                .update())
                .hasMessageContaining("is not balanced");
    }

    @Test
    void rejectsAnEntryWithoutLines() {
        assertThatThrownBy(() ->
                        jdbc.sql(
                                        """
                                        INSERT INTO journal_entries (currency, description, created_at)
                                        VALUES ('CAD', 'empty', now())
                                        """)
                                .update())
                .hasMessageContaining("is not balanced");
    }

    @Test
    void rejectsChangesToPostedEntries() {
        walletWith(1000);

        assertThatThrownBy(() -> jdbc.sql("UPDATE journal_lines SET amount_cents = 1").update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM journal_entries").update())
                .hasMessageContaining("append-only");
    }
}
