package com.agrisupply.platform.exception;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import com.agrisupply.platform.domain.VerificationTypes;

/** Collects field problems, then throws them together. The first problem of a field wins. */
public final class FieldErrors {

    private final Map<String, String> errors = new LinkedHashMap<>();

    public FieldErrors add(String field, String message) {
        errors.putIfAbsent(field, message);
        return this;
    }

    public boolean has(String field) {
        return errors.containsKey(field);
    }

    public boolean isEmpty() {
        return errors.isEmpty();
    }

    public Map<String, String> asMap() {
        return Map.copyOf(errors);
    }

    public void required(String field, Object value) {
        if (value == null || value instanceof String text && text.isBlank()
                || value instanceof Collection<?> items && items.isEmpty()) {
            add(field, "Required");
        }
    }

    public void maxLength(String field, String value, int max) {
        if (value != null && value.length() > max) {
            add(field, "At most " + max + " characters");
        }
    }

    public void matches(String field, String value, Pattern pattern, String message) {
        if (value != null && !value.isBlank() && !pattern.matcher(value).matches()) {
            add(field, message);
        }
    }

    public <E extends Enum<E>> void oneOf(String field, String value, Class<E> type) {
        if (value != null && VerificationTypes.parse(type, value) == null) {
            add(field, "Unknown value: " + value);
        }
    }

    public void positive(String field, BigDecimal value) {
        if (value != null && value.signum() <= 0) {
            add(field, "Must be greater than 0");
        }
    }

    /** One field problem as an exception, for a single check. */
    public ValidationFailedException asException() {
        return new ValidationFailedException(errors.values().stream().findFirst().orElse("Invalid input"), errors);
    }

    public void throwIfAny(String message) {
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(message, errors);
        }
    }
}
