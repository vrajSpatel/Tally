package com.vrajpatel.tally.ledger;

import com.vrajpatel.tally.account.Currency;
import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

@Table("journal_entries")
public record JournalEntry(
        @Id Long id,
        Currency currency,
        String description,
        Long reversesId,
        Instant createdAt,
        @MappedCollection(idColumn = "entry_id", keyColumn = "line_no") List<JournalLine> lines) {}
