package com.pmdb.exception;

import com.pmdb.service.FieldMetadataService;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;

/**
 * The one error format of the API:
 * <ul>
 * <li>400 {@code {"errors": {key: message}}} for anything the client sent that doesn't fit: service validation
 * ({@link FieldValidationException}), Bean Validation, unreadable or mistyped JSON and bad parameters. Keys are field
 * keys (a request property {@code tags} / {@code genres} is reported as {@code tag} / {@code genre}).</li>
 * <li>a bare 404 for anything the session can't see: a nonexistent id and a hidden entry in normal mode get exactly
 * the same response (never 403)</li>
 * <li>401 and 429 come bare from the security layer and the login.</li>
 * </ul>
 * Messages only ever describe what the client sent; nothing depends on hidden data. Labels in messages come from the
 * normal-mode field metadata, so a full-access-only field is never named.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

	private final FieldMetadataService metadata;

	public ApiExceptionHandler(FieldMetadataService metadata) {
		this.metadata = metadata;
	}

	@ExceptionHandler(FieldValidationException.class)
	ResponseEntity<ErrorResponse> invalidFields(FieldValidationException e) {
		return badRequest(e.errors());
	}

	/** Bean Validation of a request DTO, e.g. {@code runtimeMinutes: 0}. */
	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ErrorResponse> invalidRequest(MethodArgumentNotValidException e) {
		Map<String, String> errors = new LinkedHashMap<>();
		e.getBindingResult()
			.getFieldErrors()
			.forEach(f -> errors.putIfAbsent(fieldKey(f.getField()), labelled(fieldKey(f.getField()),
					f.getDefaultMessage())));
		return badRequest(errors);
	}

	/** Malformed JSON, or a value of the wrong type such as {@code "releaseDate": "soon"} or {@code "type": "BOOK"}. */
	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ErrorResponse> unreadable(HttpMessageNotReadableException e) {
		JacksonException je = jacksonCause(e);
		if (je != null) {
			String property = je.getPath()
				.stream()
				.map(JacksonException.Reference::getPropertyName)
				.filter(p -> p != null)
				.findFirst()
				.orElse(null);
			if (property != null) {
				String key = fieldKey(property);
				Class<?> target = je instanceof MismatchedInputException mi ? mi.getTargetType() : null;
				return badRequest(Map.of(key, labelled(key, expected(target))));
			}
		}
		return badRequest(Map.of("body", "is not valid JSON"));
	}

	private static JacksonException jacksonCause(Throwable e) {
		for (Throwable t = e; t != null; t = t.getCause()) {
			if (t instanceof JacksonException je) {
				return je;
			}
		}
		return null;
	}

	/** A path or query parameter of the wrong type, e.g. a malformed id or {@code ?filter=NOPE}. */
	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ResponseEntity<ErrorResponse> badParameter(MethodArgumentTypeMismatchException e) {
		return badRequest(Map.of(e.getName(), expected(e.getRequiredType())));
	}

	/** A required parameter is missing. */
	@ExceptionHandler(MissingServletRequestParameterException.class)
	ResponseEntity<ErrorResponse> missingParameter(MissingServletRequestParameterException e) {
		return badRequest(Map.of(e.getParameterName(), "is required"));
	}

	/** TMDB is not configured, rejected the key or can't be reached: 503, and the add flow offers manual entry. */
	@ExceptionHandler(TmdbUnavailableException.class)
	ResponseEntity<ErrorResponse> tmdbUnavailable(TmdbUnavailableException e) {
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
			.body(new ErrorResponse(Map.of("tmdb", e.getMessage())));
	}

	/** A bare 404, the same for "doesn't exist" and "hidden in normal mode". */
	@ExceptionHandler(NotFoundException.class)
	ResponseEntity<Void> notFound() {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
	}

	private static ResponseEntity<ErrorResponse> badRequest(Map<String, String> errors) {
		return ResponseEntity.badRequest().body(new ErrorResponse(errors));
	}

	/** {@code tags[0]} → {@code tag}, {@code genres} → {@code genre}, anything else as it is. */
	static String fieldKey(String property) {
		String p = property.replaceAll("\\[.*$", "").replaceAll("\\..*$", "");
		return switch (p) {
			case "tags" -> "tag";
			case "genres" -> "genre";
			default -> p;
		};
	}

	private String labelled(String key, String message) {
		return metadata.find(key, false).map(f -> f.label() + " " + message).orElse(message);
	}

	private static String expected(Class<?> type) {
		if (type == null) {
			return "has an invalid value";
		}
		if (type.isEnum()) {
			return "must be one of " + Arrays.stream(type.getEnumConstants())
				.map(c -> ((Enum<?>) c).name())
				.collect(Collectors.joining(", "));
		}
		if (type == LocalDate.class) {
			return "must be a date (YYYY-MM-DD)";
		}
		if (type == Integer.class || type == int.class || type == Long.class || type == long.class) {
			return "must be a whole number";
		}
		if (Collection.class.isAssignableFrom(type)) {
			return "must be a list";
		}
		if (type == String.class) {
			return "must be text";
		}
		return "has an invalid value";
	}

}
