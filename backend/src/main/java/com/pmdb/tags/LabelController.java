package com.pmdb.tags;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.pmdb.security.SessionContext;
import com.pmdb.tags.LabelService.Kind;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tags and genres: {@code GET /api/tags?q=} and {@code GET /api/genres?q=} for autocomplete and filters, and
 * {@code PATCH /api/tags/{id}} / {@code PATCH /api/genres/{id}} with {@code {"hidden": true|false}} in full mode.
 * <p>
 * In normal mode the PATCH body is read as a DTO without properties, so a sent {@code hidden} is dropped silently: the
 * call changes nothing and returns the label (or 404 for a label normal mode can't see).
 */
@RestController
public class LabelController {

	private final LabelService service;

	private final ObjectMapper mapper;

	public LabelController(LabelService service, ObjectMapper mapper) {
		this.service = service;
		this.mapper = mapper;
	}

	/** Full-mode PATCH body. Normal mode has none. */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record FullLabelRequest(Boolean hidden) {
	}

	@GetMapping("/api/tags")
	public List<?> tags(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return service.list(ctx, Kind.TAG, q, limit);
	}

	@GetMapping("/api/genres")
	public List<?> genres(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return service.list(ctx, Kind.GENRE, q, limit);
	}

	@PatchMapping("/api/tags/{id}")
	public Object patchTag(SessionContext ctx, @PathVariable UUID id, @RequestBody(required = false) JsonNode body) {
		return patch(ctx, Kind.TAG, id, body);
	}

	@PatchMapping("/api/genres/{id}")
	public Object patchGenre(SessionContext ctx, @PathVariable UUID id, @RequestBody(required = false) JsonNode body) {
		return patch(ctx, Kind.GENRE, id, body);
	}

	private Object patch(SessionContext ctx, Kind kind, UUID id, JsonNode body) {
		if (ctx.fullAccess() && body != null && body.isObject()) {
			FullLabelRequest request = mapper.treeToValue(body, FullLabelRequest.class);
			if (request.hidden() != null) {
				return service.setHidden(ctx, kind, id, request.hidden());
			}
		}
		return service.get(ctx, kind, id);
	}

}
