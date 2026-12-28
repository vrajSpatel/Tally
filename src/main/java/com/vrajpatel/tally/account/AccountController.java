package com.vrajpatel.tally.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/accounts")
class AccountController {

    record CreateAccountRequest(
            @NotBlank String name,
            @NotNull AccountType type,
            @NotNull Currency currency,
            boolean wallet) {}

    record BalanceResponse(
            long accountId,
            Currency currency,
            long balanceCents,
            long heldCents,
            long availableCents) {}

    /** {@code nextBefore} is null on the last page. */
    record EntryPage(List<AccountEntry> entries, Long nextBefore) {}

    private final AccountService accounts;

    AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    ResponseEntity<Account> create(@Valid @RequestBody CreateAccountRequest request) {
        Account account =
                accounts.create(
                        request.name(), request.type(), request.currency(), request.wallet());
        return ResponseEntity.created(URI.create("/accounts/" + account.id())).body(account);
    }

    @GetMapping("/{id}")
    Account get(@PathVariable long id) {
        return accounts.get(id);
    }

    @GetMapping("/{id}/balance")
    BalanceResponse balance(@PathVariable long id) {
        Balance balance = accounts.balance(id);
        return new BalanceResponse(
                id,
                balance.currency(),
                balance.balanceCents(),
                balance.heldCents(),
                balance.availableCents());
    }

    @GetMapping("/{id}/entries")
    EntryPage entries(
            @PathVariable long id,
            @RequestParam(defaultValue = "" + Long.MAX_VALUE) long before,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        List<AccountEntry> found = accounts.entries(id, before, limit + 1);
        if (found.size() <= limit) {
            return new EntryPage(found, null);
        }
        List<AccountEntry> page = found.subList(0, limit);
        return new EntryPage(page, page.getLast().id());
    }
}
