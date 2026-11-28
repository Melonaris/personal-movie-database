package com.pmdb.controller;

import com.pmdb.controller.dto.ErrorResponse;
import com.pmdb.controller.dto.entry.HideConflictResponse;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.HideConflictException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.exception.TmdbUnavailableException;
import com.pmdb.service.FieldMetadataService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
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
 * <li>409 {@code {"errors": {"hidden": ...}, "collections": [...]}} when a full session hides an entry that is in
 * collections that are not hidden ({@link HideConflictException}, step 28); never for a normal session.</li>
 * <li>a bare 404 for anything the session can't see: a nonexistent id and a hidden entry in normal mode get exactly
 * the same response (never 403)</li>
 * <li>401 and 429 come bare from the security layer and the login.</li>
 * <li>400 {@code {"errors": {"request": ...}}} when a change hits a database constraint (a concurrent change); the
 * constraint is never named</li>
 * <li>a bare status for everything else: 405, 415, an unknown path (404), and 500 for anything unexpected (logged
 * server-side only)</li>
 * </ul>
 * Messages only ever describe what the client sent; nothing depends on hidden data. Labels in messages come from the
 * normal-mode field metadata, so a full-access-only field is never named.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	/**
	 * Request properties whose mistyped or invalid values are reported with their full position (import files, search
	 * trees, and since step 13 the picked roles {@code addCast[i]} and the import's actors {@code people[i]}).
	 */
	private static final java.util.Set<String> POSITIONED = java.util.Set.of("entries", "filter", "sort", "addCast",
			"people");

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
		for (var f : e.getBindingResult().getFieldErrors()) {
			String key = fieldKey(f.getField());
			// lists whose items the user must find again keep the position, e.g. addCast[3].tmdbPersonId
			errors.putIfAbsent(POSITIONED.contains(key) ? f.getField() : key, labelled(key, f.getDefaultMessage()));
		}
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
				Class<?> target = je instanceof MismatchedInputException mi ? mi.getTargetType() : null;
				if (POSITIONED.contains(property)) {
					// import files and search trees: the full path, so the user can find the bad entry or condition
					return badRequest(Map.of(fullPath(je), expected(target)));
				}
				String key = fieldKey(property);
				return badRequest(Map.of(key, labelled(key, expected(target))));
			}
		}
		return badRequest(Map.of("body", "is not valid JSON"));
	}

	/** {@code entries[1].type}: a property name gets {@code .name}, an index {@code [i]}. */
	private static String fullPath(JacksonException je) {
		StringBuilder path = new StringBuilder();
		for (JacksonException.Reference ref : je.getPath()) {
			if (ref.getPropertyName() != null) {
				path.append(path.isEmpty() ? "" : ".").append(ref.getPropertyName());
			}
			else if (ref.getIndex() >= 0) {
				path.append('[').append(ref.getIndex()).append(']');
			}
		}
		return path.toString();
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

	/**
	 * 409: a full session asked to hide an entry that is in collections that are not hidden (step 28, plan.md → Feature
	 * 20, "Hiding an entry that is in collections"); the body names them, so the client can offer Force hidden. Never
	 * for a normal session (it can't hide).
	 */
	@ExceptionHandler(HideConflictException.class)
	ResponseEntity<HideConflictResponse> hideConflict(HideConflictException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
			.body(new HideConflictResponse(Map.of("hidden", HideConflictException.MESSAGE),
					e.collections().stream().map(c -> new HideConflictResponse.HeldIn(c.id(), c.name())).toList()));
	}

	/** A bare 404, the same for "doesn't exist" and "hidden in normal mode". */
	@ExceptionHandler(NotFoundException.class)
	ResponseEntity<Void> notFound() {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
	}

	/**
	 * A database constraint the service checks didn't foresee, e.g. two concurrent "start watchthrough" requests
	 * hitting the one-in-progress index. The message never names the constraint; the log only names it, never the
	 * values (the database's detail message carries them).
	 */
	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ErrorResponse> conflict(DataIntegrityViolationException e) {
		log.warn("Rejected a change that violates the database constraint {}", constraintName(e));
		return badRequest(Map.of("request", "The change conflicts with another change; reload and try again"));
	}

	private static String constraintName(Throwable e) {
		for (Throwable t = e; t != null; t = t.getCause()) {
			if (t instanceof ConstraintViolationException cve && cve.getConstraintName() != null) {
				return cve.getConstraintName();
			}
		}
		return "(unknown)";
	}

	/** A wrong method: a bare 405 (with {@code Allow}). */
	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	ResponseEntity<Void> methodNotAllowed(HttpRequestMethodNotSupportedException e) {
		return bare(e);
	}

	/** A wrong content type: a bare 415. */
	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	ResponseEntity<Void> unsupportedMediaType(HttpMediaTypeNotSupportedException e) {
		return bare(e);
	}

	/**
	 * Everything else. Spring MVC's own exceptions (an unknown path, a wrong {@code Accept}, ...) keep their status,
	 * bare. Anything unexpected is a bare 500; the exception class and stack trace are only logged, with the method
	 * and path but never the query string or the body.
	 */
	@ExceptionHandler(Exception.class)
	ResponseEntity<Void> unexpected(Exception e, HttpServletRequest request) {
		if (e instanceof org.springframework.web.ErrorResponse spring) {
			return bare(spring);
		}
		log.error("Unhandled {} on {} {}", e.getClass().getName(), request.getMethod(), request.getRequestURI(), e);
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
	}

	private static ResponseEntity<Void> bare(org.springframework.web.ErrorResponse e) {
		return ResponseEntity.status(e.getStatusCode()).headers(e.getHeaders()).build();
	}

	private static ResponseEntity<ErrorResponse> badRequest(Map<String, String> errors) {
		return ResponseEntity.badRequest().body(new ErrorResponse(errors));
	}

	/** {@code tags[0]} → {@code tag}, {@code genres} → {@code genre} (every list property to its field key), anything else as it is. */
	static String fieldKey(String property) {
		String p = property.replaceAll("\\[.*$", "").replaceAll("\\..*$", "");
		return switch (p) {
			case "tags" -> "tag";
			case "genres" -> "genre";
			case "studios" -> "studio";
			case "networks" -> "network";
			case "directors" -> "director";
			case "creators" -> "creator";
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
