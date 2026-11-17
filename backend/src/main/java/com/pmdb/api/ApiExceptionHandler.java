package com.pmdb.api;

import com.pmdb.fields.FieldValidationException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Error responses. Messages only ever describe what the client sent; nothing depends on hidden data. (Step 9 unifies
 * the error format.)
 */
@RestControllerAdvice
public class ApiExceptionHandler {

	/** 400 with {@code {"errors": {fieldKey: message}}}. */
	@ExceptionHandler(FieldValidationException.class)
	ResponseEntity<Map<String, Object>> invalidFields(FieldValidationException e) {
		return ResponseEntity.badRequest().body(Map.of("errors", e.errors()));
	}

	/** A bare 404, the same for "doesn't exist" and "hidden in normal mode". */
	@ExceptionHandler(NotFoundException.class)
	ResponseEntity<Void> notFound() {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
	}

}
