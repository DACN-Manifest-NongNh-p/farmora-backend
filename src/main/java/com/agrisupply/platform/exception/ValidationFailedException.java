package com.agrisupply.platform.exception;

import java.util.Map;

/** Input that breaks the field rules; answered as 422 with one message per field (SRD01-NFR-07). */
public class ValidationFailedException extends RuntimeException {

    private final transient Map<String, String> errors;

    public ValidationFailedException(String message, Map<String, String> errors) {
        super(message);
        this.errors = Map.copyOf(errors);
    }

    public Map<String, String> getErrors() {
        return errors;
    }
}
