package com.nitin.invoicechecker.core;

import java.math.BigDecimal;

/** The few facts about an already-approved invoice that duplicate detection needs. */
public record ApprovedRecord(
        String vendorKey,
        String invoiceKey,
        String invoiceKeyFuzzy,
        BigDecimal total,
        String invoiceDate,
        String bankKey,
        String approvedOn,
        String approvedBy) {
}
