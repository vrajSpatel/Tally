package com.vrajpatel.tally.account;

import com.vrajpatel.tally.error.ErrorCode;
import com.vrajpatel.tally.error.LedgerException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final AccountRepository accounts;
    private final BalanceRepository balances;
    private final JdbcClient jdbc;

    AccountService(AccountRepository accounts, BalanceRepository balances, JdbcClient jdbc) {
        this.accounts = accounts;
        this.balances = balances;
        this.jdbc = jdbc;
    }

    @Transactional
    public Account create(String name, AccountType type, Currency currency, boolean wallet) {
        if (wallet && type != AccountType.LIABILITY) {
            throw new LedgerException(
                    ErrorCode.INVALID_ACCOUNT, "A wallet must be a LIABILITY account");
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Account account = accounts.save(new Account(null, name, type, currency, wallet, now));
        balances.create(account.id());
        return account;
    }

    public Account get(long id) {
        return accounts.findById(id).orElseThrow(() -> notFound(id));
    }

    public Balance balance(long id) {
        return balances.find(id).orElseThrow(() -> notFound(id));
    }

    /** Newest first. Pass the last id of a page as {@code before} to get the next one. */
    public List<AccountEntry> entries(long id, long before, int limit) {
        get(id);
        return jdbc.sql(
                        """
                        SELECT l.id, l.entry_id, l.direction, l.amount_cents, e.description, e.created_at
                        FROM journal_lines l
                        JOIN journal_entries e ON e.id = l.entry_id
                        WHERE l.account_id = ? AND l.id < ?
                        ORDER BY l.id DESC
                        LIMIT ?
                        """)
                .params(id, before, limit)
                .query(AccountEntry.class)
                .list();
    }

    private static LedgerException notFound(long id) {
        return new LedgerException(ErrorCode.NOT_FOUND, "Account " + id + " does not exist");
    }
}
