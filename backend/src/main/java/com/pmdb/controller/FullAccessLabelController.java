package com.pmdb.controller;

import com.pmdb.controller.dto.label.LabelUpdateRequest;
import com.pmdb.controller.dto.label.LabelView;
import com.pmdb.controller.mapper.LabelMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.model.enums.LabelKind;
import com.pmdb.security.FullAccessOnly;
import com.pmdb.service.LabelService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Full mode only: {@code PATCH /api/tags|genres|studios|networks/{id}} with {@code {"hidden": true|false}} hides or
 * shows a tag, genre, studio or network. For a normal session (and without one) these paths don't exist
 * ({@link FullAccessOnly}); the service still ignores {@code hidden} for anything but a full session.
 * {@code DELETE /api/tags/{id}} (also full mode only) deletes a tag and removes it from every entry.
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

	/** Deletes the tag; its links to all entries (hidden and trashed ones too) go with it. 204, no body. */
	@DeleteMapping("/api/tags/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteTag(SessionContext ctx, @PathVariable UUID id) {
		labels.deleteTag(ctx, id);
	}

	@PatchMapping("/api/genres/{id}")
	public LabelView updateGenre(SessionContext ctx, @PathVariable UUID id,
			@RequestBody(required = false) LabelUpdateRequest request) {
		return mapper.toView(ctx, labels.update(ctx, LabelKind.GENRE, id, mapper.hiddenOf(ctx, request)));
	}

	/** Step 21: hides or shows a studio, like a genre. */
	@PatchMapping("/api/studios/{id}")
	public LabelView updateStudio(SessionContext ctx, @PathVariable UUID id,
			@RequestBody(required = false) LabelUpdateRequest request) {
		return mapper.toView(ctx, labels.update(ctx, LabelKind.STUDIO, id, mapper.hiddenOf(ctx, request)));
	}

	/** Step 21: hides or shows a network, like a genre. */
	@PatchMapping("/api/networks/{id}")
	public LabelView updateNetwork(SessionContext ctx, @PathVariable UUID id,
			@RequestBody(required = false) LabelUpdateRequest request) {
		return mapper.toView(ctx, labels.update(ctx, LabelKind.NETWORK, id, mapper.hiddenOf(ctx, request)));
	}

}
