package com.vrajpatel.tally.reconciliation;

import java.util.Optional;
import org.springframework.data.repository.Repository;

interface ReconciliationReportRepository extends Repository<ReconciliationReport, Long> {

    ReconciliationReport save(ReconciliationReport report);

    Optional<ReconciliationReport> findFirstByOrderByIdDesc();
}
