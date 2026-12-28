package com.vrajpatel.tally.hold;

import com.vrajpatel.tally.account.Account;
import com.vrajpatel.tally.account.AccountRepository;
import com.vrajpatel.tally.account.Balance;
import com.vrajpatel.tally.account.BalanceRepository;
import com.vrajpatel.tally.account.Direction;
import com.vrajpatel.tally.error.ErrorCode;
import com.vrajpatel.tally.error.LedgerException;
import com.vrajpatel.tally.ledger.JournalEntry;
import com.vrajpatel.tally.ledger.LedgerService;
import com.vrajpatel.tally.ledger.Line;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HoldService {

    private final HoldRepository holds;
    private final AccountRepository accounts;
    private final BalanceRepository balances;
    private final LedgerService ledger;

    HoldService(
            HoldRepository holds,
            AccountRepository accounts,
            BalanceRepository balances,
            LedgerService ledger) {
        this.holds = holds;
        this.accounts = accounts;
        this.balances = balances;
        this.ledger = ledger;
    }

    /** Sets money aside. Nothing is posted to the ledger until the hold is captured. */
    @Transactional
    public Hold create(long walletId, long toAccountId, long amountCents, String description) {
        Account wallet = findAccount(walletId);
        Account destination = findAccount(toAccountId);
        if (!wallet.wallet() || walletId == toAccountId) {
            throw new LedgerException(
                    ErrorCode.INVALID_ACCOUNT,
                    "A hold needs a wallet and a different destination account");
        }
        if (wallet.currency() != destination.currency()) {
            throw new LedgerException(
                    ErrorCode.CURRENCY_MISMATCH, "Both accounts must use the same currency");
        }

        Balance balance = balances.lock(List.of(walletId)).getFirst();
        if (balance.availableCents() < amountCents) {
            throw new LedgerException(
                    ErrorCode.INSUFFICIENT_FUNDS,
                    "Wallet %d has %d cents available"
                            .formatted(walletId, balance.availableCents()));
        }
        balances.addToHeld(walletId, amountCents);
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return holds.save(
                new Hold(
                        null,
                        walletId,
                        toAccountId,
                        amountCents,
                        description,
                        HoldStatus.ACTIVE,
                        null,
                        now));
    }

    /** Captures all or part of a hold. Whatever is not captured goes back to the wallet. */
    @Transactional
    public Hold capture(long holdId, Long requestedCents) {
        Hold hold = lockActive(holdId);
        long amount = requestedCents == null ? hold.amountCents() : requestedCents;
        if (amount > hold.amountCents()) {
            throw new LedgerException(
                    ErrorCode.CAPTURE_TOO_LARGE,
                    "Hold %d only covers %d cents".formatted(holdId, hold.amountCents()));
        }

        // Lock both accounts in order before touching either one.
        balances.lock(List.of(hold.walletId(), hold.toAccountId()));
        balances.addToHeld(hold.walletId(), -hold.amountCents());
        JournalEntry entry =
                ledger.post(
                        hold.description(),
                        List.of(
                                new Line(hold.walletId(), Direction.DEBIT, amount),
                                new Line(hold.toAccountId(), Direction.CREDIT, amount)));
        return holds.save(hold.captured(entry.id()));
    }

    @Transactional
    public Hold voidHold(long holdId) {
        Hold hold = lockActive(holdId);
        balances.addToHeld(hold.walletId(), -hold.amountCents());
        return holds.save(hold.voided());
    }

    private Hold lockActive(long holdId) {
        Hold hold =
                holds.findWithLockById(holdId)
                        .orElseThrow(() ->
                                new LedgerException(
                                        ErrorCode.NOT_FOUND, "Hold " + holdId + " does not exist"));
        if (hold.status() != HoldStatus.ACTIVE) {
            throw new LedgerException(
                    ErrorCode.HOLD_NOT_ACTIVE,
                    "Hold " + holdId + " is already " + hold.status().name().toLowerCase());
        }
        return hold;
    }

    private Account findAccount(long id) {
        return accounts.findById(id)
                .orElseThrow(() ->
                        new LedgerException(
                                ErrorCode.INVALID_ACCOUNT, "Account " + id + " does not exist"));
    }
}
