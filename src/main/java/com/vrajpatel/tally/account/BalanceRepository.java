package com.vrajpatel.tally.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class BalanceRepository {

    private static final String SELECT =
            """
            SELECT b.account_id, a.type, a.currency, a.wallet, b.balance_cents, b.held_cents
            FROM account_balances b
            JOIN accounts a ON a.id = b.account_id
            """;

    private final JdbcClient jdbc;

    BalanceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void create(long accountId) {
        jdbc.sql("INSERT INTO account_balances (account_id) VALUES (?)").param(accountId).update();
    }

    Optional<Balance> find(long accountId) {
        return jdbc.sql(SELECT + "WHERE b.account_id = ?")
                .param(accountId)
                .query(Balance.class)
                .optional();
    }

    /**
     * Locks the rows until the transaction ends. Every caller locks in account id order, so two
     * transfers that touch the same accounts queue up instead of deadlocking.
     */
    public List<Balance> lock(Collection<Long> accountIds) {
        return jdbc.sql(
                        SELECT
                                + "WHERE b.account_id IN (:ids) ORDER BY b.account_id FOR UPDATE OF b")
                .param("ids", accountIds)
                .query(Balance.class)
                .list();
    }

    public void addToBalance(long accountId, long cents) {
        jdbc.sql(
                        "UPDATE account_balances SET balance_cents = balance_cents + ? WHERE account_id = ?")
                .params(cents, accountId)
                .update();
    }

    public void addToHeld(long accountId, long cents) {
        jdbc.sql("UPDATE account_balances SET held_cents = held_cents + ? WHERE account_id = ?")
                .params(cents, accountId)
                .update();
    }
}
