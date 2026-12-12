package com.nitin.invoicechecker.core;

import static com.nitin.invoicechecker.core.TestData.codes;
import static com.nitin.invoicechecker.core.TestData.copy;
import static com.nitin.invoicechecker.core.TestData.good;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DuplicateCheckerTest {

    /** Turn an invoice map into the record the store would keep once it is approved. */
    private static ApprovedRecord approved(Map<String, Object> d) {
        return new ApprovedRecord(
                Keys.vendorKey((String) d.get("vendor_name")),
                Keys.invoiceKey((String) d.get("invoice_number")),
                Keys.invoiceKeyFuzzy((String) d.get("invoice_number")),
                Validator.money(d.get("total")),
                (String) d.get("invoice_date"),
                Keys.bankKey((String) d.get("bank_details")),
                "2026-11-02",
                "Priya");
    }

    @SafeVarargs
    private static List<String> check(Map<String, Object> incoming, Map<String, Object>... alreadyApproved) {
        List<ApprovedRecord> rows = java.util.Arrays.stream(alreadyApproved).map(DuplicateCheckerTest::approved).toList();
        // The real store only returns rows for the same vendor; mimic that.
        String vk = Keys.vendorKey((String) incoming.get("vendor_name"));
        List<ApprovedRecord> sameVendor = rows.stream().filter(r -> r.vendorKey().equals(vk)).toList();
        return codes(DuplicateChecker.check(incoming, Optional.empty(), sameVendor));
    }

    @Test
    void normalisation() {
        assertEquals(Keys.invoiceKey("INV-00123"), Keys.invoiceKey("inv 123"));
        assertEquals(Keys.invoiceKey("inv 123"), Keys.invoiceKey("INV123"));
        assertEquals("INV123", Keys.invoiceKey("INV-00123"));
        assertNotEquals(Keys.invoiceKey("INV-1203"), Keys.invoiceKey("INV-123")); // inner zeros survive
        assertEquals(Keys.vendorKey("Northgate Office Supplies Ltd."), Keys.vendorKey("NORTHGATE OFFICE SUPPLIES LIMITED"));
        assertEquals("halden print and design", Keys.vendorKey("Halden Print & Design"));
        assertEquals("", Keys.vendorKey(null));
    }

    @Test
    void nothingFlaggedOnEmptyHistory() {
        assertTrue(check(good()).isEmpty());
    }

    @Test
    void exactDuplicateBlocksDespiteFormattingDifferences() {
        Map<String, Object> again = copy(good());
        again.put("vendor_name", "ACME Limited");
        again.put("invoice_number", "A-0100"); // A-100 with a padded zero
        assertTrue(check(again, good()).contains("duplicate_invoice"));
    }

    @Test
    void sameNumberDifferentVendorIsNotADuplicate() {
        Map<String, Object> other = copy(good());
        other.put("vendor_name", "Different Co");
        assertFalse(check(other, good()).contains("duplicate_invoice"));
    }

    @Test
    void lookalikeCharactersFlagForReview() {
        Map<String, Object> first = copy(good());
        first.put("invoice_number", "INV-001");
        Map<String, Object> scan = copy(first);
        scan.put("invoice_number", "INV-OO1");
        List<String> c = check(scan, first);
        assertTrue(c.contains("near_duplicate_number"));
        assertFalse(c.contains("duplicate_invoice"));
    }

    @Test
    void sameVendorSameTotalCloseDatesFlagsReissue() {
        Map<String, Object> reissue = copy(good());
        reissue.put("invoice_number", "A-999");
        reissue.put("invoice_date", "2026-11-20");
        assertTrue(check(reissue, good()).contains("same_vendor_same_amount"));
    }

    @Test
    void sameTotalButFarApartDatesNotFlagged() {
        Map<String, Object> later = copy(good());
        later.put("invoice_number", "A-999");
        later.put("invoice_date", "2026-03-01");
        assertFalse(check(later, good()).contains("same_vendor_same_amount"));
    }

    @Test
    void bankChangeFlagged() {
        Map<String, Object> changed = copy(good());
        changed.put("invoice_number", "A-200");
        changed.put("total", 61.0);
        changed.put("bank_details", "IBAN GB99 EVIL 1111 2222 3333 44");
        assertTrue(check(changed, good()).contains("bank_details_changed"));
    }

    @Test
    void sameBankWithSpacingDifferenceNotFlagged() {
        Map<String, Object> same = copy(good());
        same.put("invoice_number", "A-200");
        same.put("total", 61.0);
        same.put("bank_details", "iban gb00test00000000 0001");
        assertFalse(check(same, good()).contains("bank_details_changed"));
    }

    @Test
    void sameFileBlocks() {
        ApprovedRecord earlier = approved(good());
        List<Issue> issues = DuplicateChecker.check(Map.of("vendor_name", "Other"), Optional.of(earlier), List.of());
        assertEquals(List.of("same_file"), codes(issues));
        assertEquals("do_not_approve", Validator.triage(issues));
    }

    @Test
    void totalsAreComparedNumerically() {
        // 633.36 and 633.360 are the same amount
        assertEquals(0, new BigDecimal("633.36").compareTo(new BigDecimal("633.360")));
        Map<String, Object> first = copy(good());
        first.put("total", "633.36");
        Map<String, Object> second = copy(first);
        second.put("invoice_number", "Z-1");
        second.put("total", 633.360);
        assertTrue(check(second, first).contains("same_vendor_same_amount"));
    }
}
