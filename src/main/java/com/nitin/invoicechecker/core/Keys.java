package com.nitin.invoicechecker.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Normalised keys used to recognise "the same" vendor, invoice number or bank account. */
public final class Keys {
    private static final Set<String> LEGAL_SUFFIXES =
            Set.of("ltd", "limited", "inc", "llc", "plc", "co", "corp", "corporation", "company", "llp", "pty", "gmbh");

    private Keys() {
    }

    /** "Northgate Office Supplies Ltd." and "NORTHGATE OFFICE SUPPLIES LIMITED" give the same key. */
    public static String vendorKey(String name) {
        if (name == null) {
            return "";
        }
        String cleaned = name.toLowerCase().replace("&", " and ").replaceAll("[^a-z0-9 ]", " ").trim();
        if (cleaned.isEmpty()) {
            return "";
        }
        List<String> words = new ArrayList<>(Arrays.asList(cleaned.split("\\s+")));
        while (!words.isEmpty() && LEGAL_SUFFIXES.contains(words.get(words.size() - 1))) {
            words.remove(words.size() - 1);
        }
        return String.join(" ", words);
    }

    /** INV-00123, inv 123 and INV123 are the same invoice. Inner zeros (INV-1203) survive. */
    public static String invoiceKey(String number) {
        return stripLeadingZeros(alnumUpper(number));
    }

    /**
     * Also treats look-alike characters as equal (O/0, I/L/1), the classic scan mistakes.
     * Translate first, then strip zeros, so INV-OO1 and INV-001 end up identical.
     */
    public static String invoiceKeyFuzzy(String number) {
        String s = alnumUpper(number).replace('O', '0').replace('I', '1').replace('L', '1');
        return stripLeadingZeros(s);
    }

    public static String bankKey(String details) {
        return alnumUpper(details);
    }

    private static String alnumUpper(String s) {
        return s == null ? "" : s.toUpperCase().replaceAll("[^A-Z0-9]", "");
    }

    private static String stripLeadingZeros(String s) {
        return s.replaceAll("(?<![0-9])0+(?=[0-9])", "");
    }
}
