package com.pmdb.controller;

import com.pmdb.controller.dto.label.LabelUpdateRequest;
import com.pmdb.controller.dto.label.LabelView;
import com.pmdb.controller.mapper.LabelMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.model.enums.LabelKind;
import com.pmdb.security.FullAccessOnly;
import com.pmdb.service.LabelService;
import java.util.UUID;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Full mode only: {@code PATCH /api/tags/{id}} / {@code PATCH /api/genres/{id}} with {@code {"hidden": true|false}}
 * hides or shows a tag or genre. For a normal session (and without one) these paths don't exist
 * ({@link FullAccessOnly}); the service still ignores {@code hidden} for anything but a full session.
 */
@FullAccessOnly
public class FullAccessLabelController {

	private final LabelService labels;

	private final LabelMapper mapper;

	public FullAccessLabelController(LabelService labels, LabelMapper mapper) {
		this.labels = labels;
		this.mapper = mapper;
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
