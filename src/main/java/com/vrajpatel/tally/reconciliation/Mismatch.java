package com.vrajpatel.tally.reconciliation;

import org.springframework.data.relational.core.mapping.Table;

@Table("reconciliation_mismatches")
public record Mismatch(String checkName, String detail) {}
