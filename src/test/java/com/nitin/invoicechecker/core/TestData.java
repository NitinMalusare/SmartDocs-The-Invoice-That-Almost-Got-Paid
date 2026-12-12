package com.nitin.invoicechecker.core;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shared builders for tests. */
final class TestData {
    static final LocalDate TODAY = LocalDate.parse("2026-12-10");

    private TestData() {
    }

    static Map<String, Object> line(String desc, double qty, double price, double amount) {
        Map<String, Object> m = new HashMap<>();
        m.put("description", desc);
        m.put("quantity", qty);
        m.put("unit_price", price);
        m.put("amount", amount);
        return m;
    }

    /** A fully consistent invoice: 3x10 + 1x20 = 50, tax 10, total 60. */
    static Map<String, Object> good() {
        Map<String, Object> d = new HashMap<>();
        d.put("is_invoice", true);
        d.put("vendor_name", "Acme Ltd");
        d.put("invoice_number", "A-100");
        d.put("invoice_date", "2026-11-01");
        d.put("invoice_date_printed", "1 November 2026");
        d.put("due_date", "2026-12-01");
        d.put("due_date_printed", "1 December 2026");
        d.put("currency", "GBP");
        List<Map<String, Object>> lines = new ArrayList<>();
        lines.add(line("Widget", 3, 10.0, 30.0));
        lines.add(line("Gadget", 1, 20.0, 20.0));
        d.put("line_items", lines);
        d.put("subtotal", 50.0);
        d.put("tax_total", 10.0);
        d.put("total", 60.0);
        d.put("bank_details", "IBAN GB00 TEST 0000 0000 0001");
        d.put("confidence", new HashMap<String, Object>(Map.of("total", "high", "invoice_number", "high")));
        d.put("warnings", new ArrayList<String>());
        return d;
    }

    static Map<String, Object> copy(Map<String, Object> d) {
        return new HashMap<>(d);
    }

    static List<String> codes(List<Issue> issues) {
        return issues.stream().map(Issue::code).toList();
    }
}
