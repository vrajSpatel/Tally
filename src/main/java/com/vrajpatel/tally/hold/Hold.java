package com.vrajpatel.tally.hold;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("holds")
public record Hold(
        @Id Long id,
        long walletId,
        long toAccountId,
        long amountCents,
        String description,
        HoldStatus status,
        Long capturedEntryId,
        Instant createdAt) {

    Hold captured(long entryId) {
        return new Hold(
                id,
                walletId,
                toAccountId,
                amountCents,
                description,
                HoldStatus.CAPTURED,
                entryId,
                createdAt);
    }

    Hold voided() {
        return new Hold(
                id,
                walletId,
                toAccountId,
                amountCents,
                description,
                HoldStatus.VOIDED,
                null,
                createdAt);
    }
}
