package com.vrajpatel.tally.hold;

import java.util.Optional;
import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.Repository;

interface HoldRepository extends Repository<Hold, Long> {

    Hold save(Hold hold);

    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<Hold> findWithLockById(long id);
}
