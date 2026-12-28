package com.vrajpatel.tally.reconciliation;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

@Table("reconciliation_reports")
public record ReconciliationReport(
        @Id Long id,
        Instant ranAt,
        boolean passed,
        long entriesChecked,
        @MappedCollection(idColumn = "report_id", keyColumn = "mismatch_no")
                List<Mismatch> mismatches) {}
