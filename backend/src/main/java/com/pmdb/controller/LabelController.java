package com.pmdb.controller;

import com.pmdb.controller.dto.label.LabelView;
import com.pmdb.controller.mapper.LabelMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.model.enums.LabelKind;
import com.pmdb.service.LabelService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tags and genres: {@code GET /api/tags?q=&limit=} and {@code GET /api/genres?q=&limit=} for autocomplete and filters
 * (hiding one is {@link FullAccessLabelController}, full mode only).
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

}
