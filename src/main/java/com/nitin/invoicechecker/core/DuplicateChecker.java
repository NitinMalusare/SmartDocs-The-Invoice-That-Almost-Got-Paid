package com.nitin.invoicechecker.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Compares a new invoice with invoices that were already approved. Pure logic: the database lookups
 * happen outside, so this can be tested without Spring or a database.
 */
public final class DuplicateChecker {
    public static final int NEAR_DUPLICATE_DAYS = 45;

    private DuplicateChecker() {
    }

    /**
     * @param sameFile   an approved invoice that came from a byte-identical file, if any
     * @param sameVendor approved invoices from the same vendor (by normalised name)
     */
    public static List<Issue> check(Map<String, Object> data, Optional<ApprovedRecord> sameFile, List<ApprovedRecord> sameVendor) {
        List<Issue> issues = new ArrayList<>();
        sameFile.ifPresent(r -> issues.add(Issue.block("same_file", null,
                "This exact file was already approved on " + r.approvedOn() + " by " + r.approvedBy() + ".")));

        String vendor = Keys.vendorKey(str(data.get("vendor_name")));
        if (vendor.isEmpty()) {
            return issues;
        }
        String ik = Keys.invoiceKey(str(data.get("invoice_number")));
        String ikf = Keys.invoiceKeyFuzzy(str(data.get("invoice_number")));
        BigDecimal total = Validator.money(data.get("total"));
        String bk = Keys.bankKey(str(data.get("bank_details")));

        for (ApprovedRecord r : sameVendor) {
            String who = "approved " + r.approvedOn() + " by " + r.approvedBy();
            if (!ik.isEmpty() && ik.equals(r.invoiceKey())) {
                issues.add(Issue.block("duplicate_invoice", "invoice_number",
                        "Same vendor and invoice number as an invoice already " + who + ". Possible double payment."));
            } else if (!ikf.isEmpty() && ikf.equals(r.invoiceKeyFuzzy())) {
                issues.add(Issue.review("near_duplicate_number", "invoice_number",
                        "Invoice number looks almost the same as one already " + who + " (O/0 or I/1 style difference)."));
            } else if (total != null && r.total() != null && r.total().compareTo(total) == 0) {
                Long gap = daysApart(r.invoiceDate(), str(data.get("invoice_date")));
                if (gap != null && gap <= NEAR_DUPLICATE_DAYS) {
                    issues.add(Issue.review("same_vendor_same_amount", "total",
                            "Same vendor, same total (" + total + ") and a date within " + NEAR_DUPLICATE_DAYS
                                    + " days of an invoice " + who + " (number '" + r.invoiceKey() + "'). Could be a re-issue."));
                }
            }
        }

        if (!bk.isEmpty()) {
            Set<String> known = sameVendor.stream().map(ApprovedRecord::bankKey)
                    .filter(k -> k != null && !k.isEmpty()).collect(Collectors.toSet());
            if (!known.isEmpty() && !known.contains(bk)) {
                issues.add(Issue.review("bank_details_changed", "bank_details",
                        "Bank details differ from this vendor's earlier invoices. Confirm with the vendor by phone, "
                                + "using a number you already hold, before paying."));
            }
        }
        return issues;
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static Long daysApart(String a, String b) {
        try {
            return Math.abs(ChronoUnit.DAYS.between(LocalDate.parse(a), LocalDate.parse(b)));
        } catch (Exception e) {
            return null;
        }
    }
}
