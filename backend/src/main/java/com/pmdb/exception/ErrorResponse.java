package com.pmdb.exception;

import java.util.Map;

/** The body of every 400: field key (or parameter name) → message. */
public record ErrorResponse(Map<String, String> errors) {
}
