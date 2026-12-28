package com.vrajpatel.tally.account;

import java.time.Instant;

public record AccountEntry(
        long id,
        long entryId,
        Direction direction,
        long amountCents,
        String description,
        Instant createdAt) {}
