package com.vrajpatel.tally.ledger;

import com.vrajpatel.tally.account.Direction;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record Line(
        @NotNull Long accountId,
        @NotNull Direction direction,
        @Positive @Max(MAX_CENTS) long amountCents) {

    /** Ten billion dollars. Keeps sums of lines far away from overflowing a long. */
    public static final long MAX_CENTS = 1_000_000_000_000L;
}
