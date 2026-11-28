package com.pmdb.controller;

import com.pmdb.controller.dto.PageResponse;
import com.pmdb.controller.dto.entry.EntryRequest;
import com.pmdb.controller.dto.entry.EntryView;
import com.pmdb.controller.dto.entry.SimilarEntryView;
import com.pmdb.controller.mapper.EntryMapper;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.SessionContext;
import com.pmdb.model.enums.EntryListFilter;
import com.pmdb.model.enums.EntrySort;
import com.pmdb.model.enums.EntryType;
import com.pmdb.service.EntryService;
import com.pmdb.service.TrashService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Entries. Responses use the DTO of the session's mode; a hidden entry in normal mode answers exactly like a
 * nonexistent one: a bare 404.
 * <ul>
 * <li>{@code GET /api/entries?filter=&type=&sort=&page=&size=}: one page with the total ({@code &hidden=} in full
 * mode)</li>
 * <li>{@code GET /api/entries/similar?title=&type=&tmdbId=}: the duplicate check of the add flow (only entries the
 * session may see)</li>
 * <li>{@code GET /api/entries/{id}}</li>
 * <li>{@code POST /api/entries} with an {@link EntryRequest}</li>
 * <li>{@code PATCH /api/entries/{id}} same body; only the properties present change</li>
 * <li>{@code DELETE /api/entries/{id}}: moves it to the trash (see TrashController)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/entries")
public class EntryController {

	private final EntryService entries;

	private final TrashService trash;

	private final EntryMapper mapper;

	public EntryController(EntryService entries, TrashService trash, EntryMapper mapper) {
		this.entries = entries;
		this.trash = trash;
		this.mapper = mapper;
	}

	@GetMapping
	public PageResponse<EntryView> list(SessionContext ctx, @RequestParam(required = false) EntryListFilter filter,
			@RequestParam(required = false) EntryType type, @RequestParam(required = false) EntrySort sort,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
			@RequestParam(required = false) String hidden) {
		// hidden is read as a plain string: normal mode ignores any value (see EntryMapper.hiddenFilterOf)
		return mapper.toPage(ctx, entries.list(ctx,
				new EntryListQuery(filter, type, sort, page, size, mapper.hiddenFilterOf(ctx, hidden))));
	}

	@GetMapping("/similar")
	public List<SimilarEntryView> similar(SessionContext ctx, @RequestParam(required = false) String title,
			@RequestParam(required = false) EntryType type, @RequestParam(required = false) Integer tmdbId) {
		return mapper.toSimilar(ctx, entries.similar(ctx, title, type, tmdbId));
	}

	@GetMapping("/{id}")
	public EntryView get(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toView(ctx, entries.get(ctx, id));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public EntryView create(SessionContext ctx, @Valid @RequestBody EntryRequest request) {
		return mapper.toView(ctx, entries.create(ctx, mapper.toInput(ctx, request), request.getLastWatchedOn(),
				request.getCollectionIds()));
	}

	@PatchMapping("/{id}")
	public EntryView update(SessionContext ctx, @PathVariable UUID id, @Valid @RequestBody EntryRequest request,
			@RequestParam(required = false) String forceHidden) {
		// forceHidden is read as a plain string: normal mode ignores any value (see EntryMapper.forceHiddenOf)
		return mapper.toView(ctx,
				entries.update(ctx, id, mapper.toInput(ctx, request), mapper.forceHiddenOf(ctx, forceHidden)));
	}

	/** Moves the entry to the trash (soft delete). */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(SessionContext ctx, @PathVariable UUID id) {
		trash.moveToTrash(ctx, id);
	}

}
