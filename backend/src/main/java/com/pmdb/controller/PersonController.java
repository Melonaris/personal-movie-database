package com.pmdb.controller;

import com.pmdb.controller.dto.PageResponse;
import com.pmdb.controller.dto.cast.PersonEntriesResponse;
import com.pmdb.controller.dto.cast.PersonListItemView;
import com.pmdb.controller.dto.cast.PersonView;
import com.pmdb.controller.dto.cast.PictureRequest;
import com.pmdb.controller.dto.cast.PictureTaskResponse;
import com.pmdb.controller.mapper.CastMapper;
import com.pmdb.controller.mapper.EntryMapper;
import com.pmdb.model.PersonBrowseQuery;
import com.pmdb.model.PictureTask;
import com.pmdb.model.SessionContext;
import com.pmdb.service.PersonService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Actors (step 13). An actor the session can't see (in normal mode a hidden one, or one only hidden or trashed entries
 * have a role of) answers with the bare 404 of a nonexistent id. No endpoint here uses the path
 * {@code /api/people/{id}} itself: that is the full-only {@code FullAccessPersonController}, which must answer every
 * other session exactly like an unknown path (no 405 from a method this controller maps).
 * <ul>
 * <li>{@code GET /api/people?q=&limit=}: actor suggestions (decision D2), the actors the session can see</li>
 * <li>{@code GET /api/people/browse?q=&sort=name|entries&noPicture=&page=&size=}: the Actors page (step 22); full mode
 * also {@code &hidden=true}</li>
 * <li>{@code GET /api/people/picture-tasks?page=&size=}: the actor picture tasks (step 25), the Tasks page's
 * section and (with {@code size=1}) its count</li>
 * <li>{@code GET /api/people/{id}/entries}: the person page (decision D1): the actor and every live entry the session
 * can see with a role of it</li>
 * <li>{@code PUT /api/people/{id}/picture} {@code {pictureUrl}}: sets or changes the picture (http / https, at most
 * 2000 characters, no user info)</li>
 * <li>{@code DELETE /api/people/{id}/picture}: removes it (never sets the unknown mark)</li>
 * <li>{@code PUT /api/people/{id}/picture-unknown}: "Leave empty" (step 25): marks the picture as deliberately unknown
 * (204; 400 {@code pictureUnknown} while the actor has a picture); {@code DELETE} on the same path clears the mark
 * (204)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/people")
public class PersonController {

	private final PersonService people;

	private final CastMapper mapper;

	private final EntryMapper entries;

	public PersonController(PersonService people, CastMapper mapper, EntryMapper entries) {
		this.people = people;
		this.mapper = mapper;
		this.entries = entries;
	}

	/** Actor suggestions (decision D2): the actors the session can see whose name contains {@code q}, by name. */
	@GetMapping
	public List<PersonView> search(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "20") int limit) {
		return mapper.toViews(ctx, people.search(ctx, q, limit));
	}

	/**
	 * The Actors page (step 22): one page of the actors the session can see, each with its entry count and newest entry
	 * ({@code hidden=true} filters in full mode only; a normal session's value is ignored).
	 */
	@GetMapping("/browse")
	public PageResponse<PersonListItemView> browse(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(required = false) String sort, @RequestParam(defaultValue = "false") boolean noPicture,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + PersonBrowseQuery.DEFAULT_SIZE) int size,
			@RequestParam(required = false) String hidden) {
		// hidden is read as a plain string: normal mode ignores any value (CastMapper.toBrowseQuery)
		return mapper.toBrowsePage(ctx,
				people.browse(ctx, mapper.toBrowseQuery(ctx, q, sort, noPicture, page, size, hidden)));
	}

	/**
	 * The actor picture tasks (step 25, plan.md → Feature 16): actors the session can see with a role on a live entry,
	 * without a picture and without the unknown mark, by name; {@code total} is the Tasks badge's actor count.
	 */
	@GetMapping("/picture-tasks")
	public PageResponse<PictureTaskResponse> pictureTasks(SessionContext ctx,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + PictureTask.DEFAULT_SIZE) int size) {
		return mapper.toPictureTaskPage(ctx, people.pictureTasks(ctx, page, size));
	}

	@GetMapping("/{id}/entries")
	public PersonEntriesResponse entries(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toPersonEntries(ctx, people.entries(ctx, id), e -> entries.toView(ctx, e));
	}

	@PutMapping("/{id}/picture")
	public PersonView setPicture(SessionContext ctx, @PathVariable UUID id, @Valid @RequestBody PictureRequest request) {
		return mapper.toView(ctx, people.setPicture(ctx, id, request.pictureUrl()));
	}

	@DeleteMapping("/{id}/picture")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void removePicture(SessionContext ctx, @PathVariable UUID id) {
		people.removePicture(ctx, id);
	}

	@PutMapping("/{id}/picture-unknown")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void markPictureUnknown(SessionContext ctx, @PathVariable UUID id) {
		people.markPictureUnknown(ctx, id, true);
	}

	@DeleteMapping("/{id}/picture-unknown")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void clearPictureUnknown(SessionContext ctx, @PathVariable UUID id) {
		people.markPictureUnknown(ctx, id, false);
	}

}
