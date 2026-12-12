package com.nitin.invoicechecker.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic checks on extracted invoice data.
 *
 * <p>The AI only <em>reads</em> the invoice. Whether it is safe to approve is decided here, by plain
 * code a person can read and test. The model can add warnings but can never remove an issue or mark
 * an invoice safe: there is no input here that does either.
 *
 * <p>Invoice data is a {@code Map<String,Object>} (what Jackson produces from JSON), so this class
 * has no dependencies at all.
 */
public final class Validator {
    public static final BigDecimal TOLERANCE = new BigDecimal("0.02");
    public static final int STALE_DAYS = 365;

    private static final List<String> KEY_FIELDS = List.of("vendor_name", "invoice_number", "invoice_date", "total", "currency");
    private static final List<String> LOW_CONF_FIELDS = List.of(
            "vendor_name", "invoice_number", "invoice_date", "total", "currency", "due_date", "subtotal", "tax_total", "bank_details");
    private static final Pattern AMBIGUOUS_DATE = Pattern.compile("^\\s*(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{2,4})\\s*$");

    private Validator() {
    }

    /** Parse a number or numeric string to BigDecimal; null if missing or unreadable. */
    public static BigDecimal money(Object value) {
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.toString().replace(",", "").trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A value counts as present only if it has something other than whitespace in it. */
    private static boolean present(Object v) {
        return v != null && !v.toString().isBlank();
    }

    /** 12/03/2026 could be 12 March or 3 December. 25/03/2026 cannot. 05/05/2026 means the same either way. */
    public static boolean dateIsAmbiguous(String printed) {
        if (printed == null) {
            return false;
        }
        Matcher m = AMBIGUOUS_DATE.matcher(printed);
        if (!m.matches()) {
            return false;
        }
        int a = Integer.parseInt(m.group(1));
        int b = Integer.parseInt(m.group(2));
        return a <= 12 && b <= 12 && a != b;
    }

    private static LocalDate parseIso(Object v) {
        try {
            return v == null ? null : LocalDate.parse(v.toString());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static List<Issue> validate(Map<String, Object> data, LocalDate today) {
        List<Issue> issues = new ArrayList<>();

        if (Boolean.FALSE.equals(data.get("is_invoice"))) {
            issues.add(Issue.block("not_an_invoice", null,
                    "This does not look like an invoice (statement, delivery note, etc.). Do not approve for payment."));
            return issues;
        }

        // 1. Required fields
        for (String f : KEY_FIELDS) {
            if (!present(data.get(f))) {
                issues.add(Issue.review("missing_field", f, "'" + f + "' was not found on the document."));
            }
        }

        // 2. Low-confidence reads
        Object confObj = data.get("confidence");
        Map<String, Object> conf = confObj instanceof Map ? (Map<String, Object>) confObj : Map.of();
        for (String f : LOW_CONF_FIELDS) {
            if ("low".equals(conf.get(f)) && present(data.get(f))) {
                issues.add(Issue.review("low_confidence", f, "The reader was not sure about '" + f + "'. Check it against the document."));
            }
        }

        // 3. Amounts
        BigDecimal total = money(data.get("total"));
        BigDecimal subtotal = money(data.get("subtotal"));
        BigDecimal tax = money(data.get("tax_total"));
        for (String f : List.of("total", "subtotal", "tax_total")) {
            if (present(data.get(f)) && money(data.get(f)) == null) {
                issues.add(Issue.review("unreadable_amount", f, "'" + f + "' is not a readable number: " + data.get(f)));
            }
        }

        List<Map<String, Object>> lines = data.get("line_items") instanceof List
                ? (List<Map<String, Object>>) data.get("line_items") : List.of();
        List<BigDecimal> lineAmounts = new ArrayList<>();
        if (lines.isEmpty()) {
            issues.add(Issue.review("no_line_items", "line_items", "No line items were extracted, so the totals cannot be cross-checked."));
        }
        int i = 0;
        for (Map<String, Object> li : lines) {
            i++;
            BigDecimal qty = money(li.get("quantity"));
            BigDecimal price = money(li.get("unit_price"));
            BigDecimal amt = money(li.get("amount"));
            if (present(li.get("amount")) && amt == null) {
                issues.add(Issue.review("unreadable_amount", "line_items." + i, "Line " + i + ": amount is not a readable number."));
            }
            if (amt != null) {
                lineAmounts.add(amt);
            }
            if (qty != null && price != null && amt != null && qty.multiply(price).subtract(amt).abs().compareTo(TOLERANCE) > 0) {
                issues.add(Issue.review("line_math", "line_items." + i,
                        "Line " + i + ": " + qty + " x " + price + " = " + qty.multiply(price) + ", but the line amount is " + amt + "."));
            }
        }

        boolean allLinesReadable = !lines.isEmpty() && lineAmounts.size() == lines.size();
        BigDecimal linesSum = allLinesReadable ? lineAmounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add) : null;

        if (linesSum != null && subtotal != null && linesSum.subtract(subtotal).abs().compareTo(TOLERANCE) > 0) {
            issues.add(Issue.review("subtotal_mismatch", "subtotal",
                    "Line items add up to " + linesSum + ", but the subtotal says " + subtotal + "."));
        }

        BigDecimal net = subtotal != null ? subtotal : linesSum;
        if (net != null && total != null) {
            BigDecimal expected = net.add(tax != null ? tax : BigDecimal.ZERO);
            if (expected.subtract(total).abs().compareTo(TOLERANCE) > 0) {
                String taxNote = tax != null ? " + tax " + tax : " (no tax shown)";
                issues.add(Issue.review("total_mismatch", "total",
                        "Net " + net + taxNote + " = " + expected + ", but the invoice total says " + total + "."));
            }
        }

        if (total != null) {
            if (total.signum() < 0) {
                issues.add(Issue.review("negative_total", "total", "Negative total: this looks like a credit note, not a bill to pay."));
            } else if (total.signum() == 0) {
                issues.add(Issue.review("zero_total", "total", "The total is zero."));
            }
        }

        // 4. Dates
        LocalDate invD = parseIso(data.get("invoice_date"));
        LocalDate dueD = parseIso(data.get("due_date"));
        if (present(data.get("invoice_date")) && invD == null) {
            issues.add(Issue.review("invalid_date", "invoice_date", "Invoice date '" + data.get("invoice_date") + "' is not a valid date."));
        }
        if (present(data.get("due_date")) && dueD == null) {
            issues.add(Issue.review("invalid_date", "due_date", "Due date '" + data.get("due_date") + "' is not a valid date."));
        }
        if (invD != null) {
            if (invD.isAfter(today)) {
                issues.add(Issue.review("future_date", "invoice_date", "Invoice date " + invD + " is in the future."));
            } else if (invD.plusDays(STALE_DAYS).isBefore(today)) {
                issues.add(Issue.review("stale_invoice", "invoice_date", "Invoice is more than " + STALE_DAYS + " days old."));
            }
        }
        if (invD != null && dueD != null && dueD.isBefore(invD)) {
            issues.add(Issue.review("due_before_invoice", "due_date", "Due date is earlier than the invoice date."));
        }
        for (String f : List.of("invoice_date", "due_date")) {
            Object printed = data.get(f + "_printed");
            if (printed != null && dateIsAmbiguous(printed.toString())) {
                issues.add(Issue.review("ambiguous_date", f,
                        "Printed date '" + printed + "' can be read day/month or month/day. Confirm it."));
            }
        }

        // 5. Anything the reader itself flagged about the document
        if (data.get("warnings") instanceof List<?> ws) {
            for (Object w : ws) {
                issues.add(Issue.review("reader_warning", null, "Reader note: " + w));
            }
        }
        return issues;
    }

    /** "do_not_approve" if any issue blocks, "needs_review" if any needs a look, otherwise "safe". */
    public static String triage(List<Issue> issues) {
        Set<String> severities = new java.util.HashSet<>();
        issues.forEach(x -> severities.add(x.severity()));
        if (severities.contains("block")) {
            return "do_not_approve";
        }
        return severities.contains("review") ? "needs_review" : "safe";
    }
}
