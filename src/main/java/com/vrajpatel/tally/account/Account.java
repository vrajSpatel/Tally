package com.vrajpatel.tally.account;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("accounts")
public record Account(
        @Id Long id,
        String name,
        AccountType type,
        Currency currency,
        boolean wallet,
        Instant createdAt) {}
