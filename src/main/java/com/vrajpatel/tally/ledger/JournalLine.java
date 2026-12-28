package com.vrajpatel.tally.ledger;

import com.vrajpatel.tally.account.Currency;
import com.vrajpatel.tally.account.Direction;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("journal_lines")
public record JournalLine(
        @Id Long id, long accountId, Currency currency, Direction direction, long amountCents) {}
