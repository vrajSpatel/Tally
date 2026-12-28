package com.vrajpatel.tally.ledger;

import com.vrajpatel.tally.account.Balance;
import com.vrajpatel.tally.account.BalanceRepository;
import com.vrajpatel.tally.account.Currency;
import com.vrajpatel.tally.account.Direction;
import com.vrajpatel.tally.error.ErrorCode;
import com.vrajpatel.tally.error.LedgerException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerService {

    private final JournalEntryRepository entries;
    private final BalanceRepository balances;

    LedgerService(JournalEntryRepository entries, BalanceRepository balances) {
        this.entries = entries;
        this.balances = balances;
    }

    @Transactional
    public JournalEntry post(String description, List<Line> lines) {
        return post(description, lines, null);
    }

    @Transactional
    public JournalEntry reverse(long entryId) {
        // The lock makes a second reversal of the same entry wait, then see the first one.
        JournalEntry original =
                entries.findWithLockById(entryId)
                        .orElseThrow(() ->
                                new LedgerException(
                                        ErrorCode.NOT_FOUND,
                                        "Transfer " + entryId + " does not exist"));
        if (entries.existsByReversesId(entryId)) {
            throw new LedgerException(
                    ErrorCode.ALREADY_REVERSED, "Transfer " + entryId + " is already reversed");
        }
        List<Line> lines =
                original.lines().stream()
                        .map(line ->
                                new Line(
                                        line.accountId(),
                                        line.direction().opposite(),
                                        line.amountCents()))
                        .toList();
        return post("Reversal of " + entryId, lines, entryId);
    }

    private JournalEntry post(String description, List<Line> lines, Long reversesId) {
        requireBalanced(lines);

        Map<Long, Balance> accounts = lockAccounts(lines);
        Currency currency = requireSameCurrency(accounts);

        Map<Long, Long> changes = balanceChanges(lines, accounts);
        changes.forEach((accountId, change) -> {
            requireFunds(accounts.get(accountId), change);
            balances.addToBalance(accountId, change);
        });

        List<JournalLine> journalLines =
                lines.stream()
                        .map(line ->
                                new JournalLine(
                                        null,
                                        line.accountId(),
                                        currency,
                                        line.direction(),
                                        line.amountCents()))
                        .toList();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return entries.save(
                new JournalEntry(null, currency, description, reversesId, now, journalLines));
    }

    private Map<Long, Balance> lockAccounts(List<Line> lines) {
        Set<Long> ids = lines.stream().map(Line::accountId).collect(Collectors.toSet());
        Map<Long, Balance> accounts =
                balances.lock(ids).stream()
                        .collect(Collectors.toMap(Balance::accountId, Function.identity()));
        for (Long id : ids) {
            if (!accounts.containsKey(id)) {
                throw new LedgerException(
                        ErrorCode.INVALID_ACCOUNT, "Account " + id + " does not exist");
            }
        }
        return accounts;
    }

    static void requireBalanced(List<Line> lines) {
        long debits = total(lines, Direction.DEBIT);
        long credits = total(lines, Direction.CREDIT);
        if (debits != credits) {
            throw new LedgerException(
                    ErrorCode.UNBALANCED_ENTRY,
                    "Debits (%d) must equal credits (%d)".formatted(debits, credits));
        }
    }

    private static long total(List<Line> lines, Direction direction) {
        return lines.stream()
                .filter(line -> line.direction() == direction)
                .mapToLong(Line::amountCents)
                .reduce(0, Math::addExact);
    }

    private static Currency requireSameCurrency(Map<Long, Balance> accounts) {
        Set<Currency> currencies =
                accounts.values().stream().map(Balance::currency).collect(Collectors.toSet());
        if (currencies.size() > 1) {
            throw new LedgerException(
                    ErrorCode.CURRENCY_MISMATCH,
                    "All accounts in a transfer must use the same currency");
        }
        return currencies.iterator().next();
    }

    /** Net change per account, so an account that appears on several lines is checked once. */
    static Map<Long, Long> balanceChanges(List<Line> lines, Map<Long, Balance> accounts) {
        return lines.stream()
                .collect(
                        Collectors.toMap(
                                Line::accountId,
                                line ->
                                        accounts.get(line.accountId())
                                                .type()
                                                .balanceChange(
                                                        line.direction(), line.amountCents()),
                                Math::addExact));
    }

    static void requireFunds(Balance account, long change) {
        if (account.wallet() && change < 0 && account.availableCents() + change < 0) {
            throw new LedgerException(
                    ErrorCode.INSUFFICIENT_FUNDS,
                    "Wallet %d has %d cents available"
                            .formatted(account.accountId(), account.availableCents()));
        }
    }
}
