package com.vrajpatel.tally.reconciliation;

import com.vrajpatel.tally.error.ErrorCode;
import com.vrajpatel.tally.error.LedgerException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    /**
     * Each query returns one line of text per problem it finds, so no rows means the check passed.
     */
    private static final Map<String, String> CHECKS =
            Map.of(
                    "ENTRY_BALANCED",
                    """
                    SELECT format('entry %s is off by %s cents', e.id, SUM(
                        CASE l.direction WHEN 'DEBIT' THEN l.amount_cents ELSE -l.amount_cents END))
                    FROM journal_entries e
                    LEFT JOIN journal_lines l ON l.entry_id = e.id
                    GROUP BY e.id
                    HAVING SUM(CASE l.direction WHEN 'DEBIT' THEN l.amount_cents
                                                ELSE -l.amount_cents END) IS DISTINCT FROM 0
                    """,
                    "CURRENCY_TOTALS",
                    """
                    SELECT format('%s debits and credits differ by %s cents', currency, SUM(
                        CASE direction WHEN 'DEBIT' THEN amount_cents ELSE -amount_cents END))
                    FROM journal_lines
                    GROUP BY currency
                    HAVING SUM(CASE direction WHEN 'DEBIT' THEN amount_cents
                                              ELSE -amount_cents END) <> 0
                    """,
                    "CACHED_BALANCE",
                    """
                    SELECT format('account %s: cached %s, entries say %s',
                                  account_id, c.balance_cents, l.balance_cents)
                    FROM ledger_balances l
                    LEFT JOIN account_balances c USING (account_id)
                    WHERE c.balance_cents IS DISTINCT FROM l.balance_cents
                    """,
                    "HELD_AMOUNT",
                    """
                    SELECT format('account %s: cached hold %s, active holds say %s',
                                  b.account_id, b.held_cents, COALESCE(SUM(h.amount_cents), 0))
                    FROM account_balances b
                    LEFT JOIN holds h ON h.wallet_id = b.account_id AND h.status = 'ACTIVE'
                    GROUP BY b.account_id
                    HAVING b.held_cents <> COALESCE(SUM(h.amount_cents), 0)
                    """,
                    "NEGATIVE_WALLET",
                    """
                    SELECT format('wallet %s is at %s cents', account_id, balance_cents)
                    FROM ledger_balances
                    JOIN accounts ON accounts.id = account_id
                    WHERE wallet AND balance_cents < 0
                    """);

    private final ReconciliationReportRepository reports;
    private final JdbcClient jdbc;

    ReconciliationService(ReconciliationReportRepository reports, JdbcClient jdbc) {
        this.reports = reports;
        this.jdbc = jdbc;
    }

    /** Repeatable read gives every check the same snapshot while transfers keep coming in. */
    @Scheduled(cron = "${tally.reconciliation.cron}")
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public ReconciliationReport run() {
        List<Mismatch> mismatches =
                CHECKS.entrySet().stream()
                        .flatMap(check -> findMismatches(check.getKey(), check.getValue()))
                        .toList();
        long entries = jdbc.sql("SELECT count(*) FROM journal_entries").query(Long.class).single();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        ReconciliationReport report =
                reports.save(
                        new ReconciliationReport(
                                null, now, mismatches.isEmpty(), entries, mismatches));

        if (report.passed()) {
            log.info("Reconciliation passed, {} entries checked", entries);
        } else {
            log.error("Reconciliation found {} mismatches: {}", mismatches.size(), mismatches);
        }
        return report;
    }

    public ReconciliationReport latest() {
        return reports.findFirstByOrderByIdDesc()
                .orElseThrow(() ->
                        new LedgerException(ErrorCode.NOT_FOUND, "Reconciliation has not run yet"));
    }

    private Stream<Mismatch> findMismatches(String check, String sql) {
        return jdbc.sql(sql).query(String.class).list().stream()
                .map(detail -> new Mismatch(check, detail));
    }
}
