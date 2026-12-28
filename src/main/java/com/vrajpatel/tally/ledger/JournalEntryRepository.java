package com.vrajpatel.tally.ledger;

import java.util.Optional;
import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.Repository;

interface JournalEntryRepository extends Repository<JournalEntry, Long> {

    JournalEntry save(JournalEntry entry);

    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<JournalEntry> findWithLockById(long id);

    boolean existsByReversesId(long id);
}
