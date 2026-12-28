package com.vrajpatel.tally.account;

public record Balance(
        long accountId,
        AccountType type,
        Currency currency,
        boolean wallet,
        long balanceCents,
        long heldCents) {

    public long availableCents() {
        return balanceCents - heldCents;
    }
}
