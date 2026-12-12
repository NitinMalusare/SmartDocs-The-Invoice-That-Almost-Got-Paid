package com.nitin.invoicechecker.extract;

import java.util.Map;

/** Reads an invoice file and returns the fields exactly as printed. */
public interface Extractor {

    /** "claude" (real model) or "mock" (hand-written test answers). Shown to the clerk. */
    String name();

    Map<String, Object> extract(byte[] file, String mimeType, String filename) throws ExtractionException;
}
