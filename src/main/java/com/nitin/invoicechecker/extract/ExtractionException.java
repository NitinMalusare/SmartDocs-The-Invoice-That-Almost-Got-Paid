package com.nitin.invoicechecker.extract;

public class ExtractionException extends Exception {
    private final boolean upstream;

    /** @param upstream true if the AI service failed (HTTP 502), false if the request itself was wrong (HTTP 400). */
    public ExtractionException(String message, boolean upstream) {
        super(message);
        this.upstream = upstream;
    }

    public ExtractionException(String message, boolean upstream, Throwable cause) {
        super(message, cause);
        this.upstream = upstream;
    }

    public boolean isUpstream() {
        return upstream;
    }
}
