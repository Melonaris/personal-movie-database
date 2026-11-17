package com.pmdb.controller;

import com.pmdb.controller.dto.label.LabelUpdateRequest;
import com.pmdb.controller.dto.label.LabelView;
import com.pmdb.controller.mapper.LabelMapper;
import com.pmdb.model.enums.LabelKind;
import com.pmdb.security.SessionContext;
import com.pmdb.service.LabelService;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tags and genres: {@code GET /api/tags?q=&limit=} and {@code GET /api/genres?q=&limit=} for autocomplete and filters,
 * and {@code PATCH /api/tags/{id}} / {@code PATCH /api/genres/{id}} with {@code {"hidden": true|false}} in full mode.
 * In normal mode the PATCH changes nothing and returns the label (or 404 for a label normal mode cannot see).
 */
@RestController
public class LabelController {

	private final LabelService labels;

	private final LabelMapper mapper;

	public LabelController(LabelService labels, LabelMapper mapper) {
		this.labels = labels;
		this.mapper = mapper;
	}

	@GetMapping("/api/tags")
	public List<LabelView> tags(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return mapper.toViews(ctx, labels.search(ctx, LabelKind.TAG, q, limit));
	}

	@GetMapping("/api/genres")
	public List<LabelView> genres(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return mapper.toViews(ctx, labels.search(ctx, LabelKind.GENRE, q, limit));
	}

	@PatchMapping("/api/tags/{id}")
	public LabelView updateTag(SessionContext ctx, @PathVariable UUID id,
			@RequestBody(required = false) LabelUpdateRequest request) {
		return mapper.toView(ctx, labels.update(ctx, LabelKind.TAG, id, mapper.hiddenOf(ctx, request)));
	}

	@PatchMapping("/api/genres/{id}")
	public LabelView updateGenre(SessionContext ctx, @PathVariable UUID id,
			@RequestBody(required = false) LabelUpdateRequest request) {
		return mapper.toView(ctx, labels.update(ctx, LabelKind.GENRE, id, mapper.hiddenOf(ctx, request)));
	}

}
