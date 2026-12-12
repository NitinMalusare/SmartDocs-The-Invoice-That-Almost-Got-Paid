package com.nitin.invoicechecker.core;

/**
 * One problem found on an invoice.
 *
 * @param code     machine-readable name, e.g. "total_mismatch"
 * @param severity "block" (must not be approved) or "review" (a human must look)
 * @param field    which field it concerns, or null
 * @param message  plain-English explanation shown to the clerk
 */
public record Issue(String code, String severity, String field, String message) {
    public static Issue block(String code, String field, String message) {
        return new Issue(code, "block", field, message);
    }

    public static Issue review(String code, String field, String message) {
        return new Issue(code, "review", field, message);
    }
}
