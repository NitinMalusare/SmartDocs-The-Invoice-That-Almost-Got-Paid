package com.nitin.invoicechecker.core;

import static com.nitin.invoicechecker.core.TestData.TODAY;
import static com.nitin.invoicechecker.core.TestData.codes;
import static com.nitin.invoicechecker.core.TestData.good;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ValidatorTest {

    private static List<String> codesFor(Map<String, Object> d) {
        return codes(Validator.validate(d, TODAY));
    }

    @Test
    void consistentInvoiceHasNoIssues() {
        assertTrue(Validator.validate(good(), TODAY).isEmpty());
        assertEquals("safe", Validator.triage(List.of()));
    }

    @Test
    void totalMismatch() {
        Map<String, Object> d = good();
        d.put("total", 70.0);
        assertTrue(codesFor(d).contains("total_mismatch"));
    }

    @Test
    void roundingWithinToleranceIsFine() {
        Map<String, Object> d = good();
        d.put("total", 60.01);
        assertTrue(Validator.validate(d, TODAY).isEmpty());
    }

    @Test
    void lineMathAndSubtotal() {
        Map<String, Object> d = good();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines = (List<Map<String, Object>>) d.get("line_items");
        lines.get(0).put("amount", 33.0);
        List<String> c = codesFor(d);
        assertTrue(c.contains("line_math"));
        assertTrue(c.contains("subtotal_mismatch"));
    }

    @Test
    void subtotalMismatch() {
        Map<String, Object> d = good();
        d.put("subtotal", 55.0);
        assertTrue(codesFor(d).contains("subtotal_mismatch"));
    }

    @Test
    void missingRequiredFields() {
        for (String f : List.of("vendor_name", "invoice_number", "invoice_date", "total", "currency")) {
            Map<String, Object> d = good();
            d.put(f, null);
            boolean flagged = Validator.validate(d, TODAY).stream()
                    .anyMatch(i -> i.code().equals("missing_field") && f.equals(i.field()));
            assertTrue(flagged, f);
        }
    }

    @Test
    void whitespaceOnlyValuesCountAsMissing() {
        Map<String, Object> d = good();
        d.put("vendor_name", "   ");
        d.put("invoice_number", "\t");
        boolean vendorFlagged = Validator.validate(d, TODAY).stream()
                .anyMatch(i -> i.code().equals("missing_field") && "vendor_name".equals(i.field()));
        boolean numberFlagged = Validator.validate(d, TODAY).stream()
                .anyMatch(i -> i.code().equals("missing_field") && "invoice_number".equals(i.field()));
        assertTrue(vendorFlagged);
        assertTrue(numberFlagged);
    }

    @Test
    void noLineItemsCannotCrossCheck() {
        Map<String, Object> d = good();
        d.put("line_items", List.of());
        assertTrue(codesFor(d).contains("no_line_items"));
    }

    @Test
    void totalCheckedAgainstLineSumWhenSubtotalMissing() {
        Map<String, Object> d = good();
        d.put("subtotal", null);
        d.put("total", 99.0);
        assertTrue(codesFor(d).contains("total_mismatch"));
    }

    @Test
    void negativeAndZeroTotal() {
        Map<String, Object> d = good();
        d.put("total", -60.0);
        assertTrue(codesFor(d).contains("negative_total"));
        d.put("total", 0);
        assertTrue(codesFor(d).contains("zero_total"));
    }

    @Test
    void dates() {
        Map<String, Object> d = good();
        d.put("invoice_date", "2027-02-01");
        assertTrue(codesFor(d).contains("future_date"));
        d.put("invoice_date", "2025-01-01");
        assertTrue(codesFor(d).contains("stale_invoice"));
        d.put("invoice_date", "2026-11-01");
        d.put("due_date", "2026-10-01");
        assertTrue(codesFor(d).contains("due_before_invoice"));
        d.put("due_date", "not a date");
        assertTrue(codesFor(d).contains("invalid_date"));
    }

    @Test
    void ambiguousDates() {
        assertTrue(Validator.dateIsAmbiguous("03/04/2026"));
        assertFalse(Validator.dateIsAmbiguous("25/03/2026")); // 25 cannot be a month
        assertFalse(Validator.dateIsAmbiguous("05/05/2026")); // same either way
        assertFalse(Validator.dateIsAmbiguous("14 March 2026"));
        assertFalse(Validator.dateIsAmbiguous(null));
    }

    @Test
    void ambiguousPrintedDateIsFlagged() {
        Map<String, Object> d = good();
        d.put("invoice_date_printed", "03/04/2026");
        assertTrue(codesFor(d).contains("ambiguous_date"));
    }

    @Test
    void lowConfidenceFlaggedOnlyWhenLow() {
        Map<String, Object> d = good();
        @SuppressWarnings("unchecked")
        Map<String, Object> conf = (Map<String, Object>) d.get("confidence");
        conf.put("total", "medium");
        assertTrue(Validator.validate(d, TODAY).isEmpty());
        conf.put("total", "low");
        assertTrue(codesFor(d).contains("low_confidence"));
    }

    @Test
    void unreadableAmount() {
        Map<String, Object> d = good();
        d.put("total", "£60.00");
        assertTrue(codesFor(d).contains("unreadable_amount"));
    }

    @Test
    void typedAmountsWithCommasAreAccepted() {
        Map<String, Object> d = good();
        d.put("total", "60.00");
        assertTrue(Validator.validate(d, TODAY).isEmpty());
        assertEquals(new java.math.BigDecimal("1200.50"), Validator.money("1,200.50"));
    }

    @Test
    void readerWarningForcesReview() {
        Map<String, Object> d = good();
        d.put("warnings", List.of("Handwritten change next to the total"));
        assertEquals("needs_review", Validator.triage(Validator.validate(d, TODAY)));
    }

    @Test
    void notAnInvoiceBlocks() {
        Map<String, Object> d = good();
        d.put("is_invoice", false);
        assertEquals("do_not_approve", Validator.triage(Validator.validate(d, TODAY)));
    }

    @Test
    void injectedFieldsCannotMakeAnInvoiceSafe() {
        Map<String, Object> d = good();
        d.put("total", 70.0);
        d.put("status", "safe");
        d.put("approved", true);
        assertEquals("needs_review", Validator.triage(Validator.validate(d, TODAY)));
    }
}
