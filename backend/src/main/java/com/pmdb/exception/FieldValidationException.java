package com.pmdb.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One or more field values were rejected. {@link #errors()} maps field key to message. Messages only describe what
 * the client sent; a key that only exists in full mode is reported in normal mode exactly like a key that does not
 * exist at all.
 */
public class FieldValidationException extends RuntimeException {

	private final Map<String, String> errors;

	public FieldValidationException(Map<String, String> errors) {
		super(format(errors));
		this.errors = Collections.unmodifiableMap(new LinkedHashMap<>(errors));
	}

	public FieldValidationException(String fieldKey, String message) {
		this(Map.of(fieldKey, message));
	}

	public Map<String, String> errors() {
		return errors;
	}

	private static String format(Map<String, String> errors) {
		StringBuilder sb = new StringBuilder("Invalid field values:");
		errors.forEach((k, v) -> sb.append(" ").append(k).append(": ").append(v).append(";"));
		return sb.toString();
	}

}
