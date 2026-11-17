package com.pmdb.entry;

import com.pmdb.entry.EntryDtos.EntryView;
import com.pmdb.entry.EntryDtos.Page;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.enums.EntryListFilter;
import com.pmdb.model.enums.EntrySort;
import com.pmdb.model.enums.EntryType;
import com.pmdb.security.SessionContext;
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
import tools.jackson.databind.JsonNode;

/**
 * Entries. Request and response bodies use the DTOs of the session's mode (see {@link EntryDtos}); a hidden entry in
 * normal mode answers exactly like a nonexistent one: a bare 404.
 * <ul>
 * <li>{@code GET /api/entries?filter=&type=&sort=&page=&size=}: one page with the total ({@code &hidden=} in full
 * mode)</li>
 * <li>{@code GET /api/entries/{id}}</li>
 * <li>{@code POST /api/entries} {@code {"fields": {key: {state, value}}}} (+ {@code hidden} in full mode)</li>
 * <li>{@code PATCH /api/entries/{id}} same body; only the given fields change</li>
 * <li>{@code DELETE /api/entries/{id}}: moves it to the trash (see TrashController)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/entries")
public class EntryController {

	private final EntryService service;

	private final EntryRequestReader reader;

	public EntryController(EntryService service, EntryRequestReader reader) {
		this.service = service;
		this.reader = reader;
	}

	@GetMapping
	public Page<EntryView> list(SessionContext ctx, @RequestParam(required = false) EntryListFilter filter,
			@RequestParam(required = false) EntryType type, @RequestParam(required = false) EntrySort sort,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
			@RequestParam(required = false) String hidden) {
		// The hidden filter only exists in full mode. It is read as a plain string and parsed only there, so normal mode
		// ignores it exactly like any unknown parameter (even an invalid value can't make a difference).
		Boolean hiddenFilter = ctx.fullAccess() && hidden != null ? Boolean.valueOf(hidden) : null;
		return service.list(ctx, new EntryListQuery(filter, type, sort, page, size, hiddenFilter));
	}

	@GetMapping("/{id}")
	public EntryView get(SessionContext ctx, @PathVariable UUID id) {
		return service.get(ctx, id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public EntryView create(SessionContext ctx, @RequestBody JsonNode body) {
		return service.create(ctx, reader.read(ctx, body));
	}

	@PatchMapping("/{id}")
	public EntryView update(SessionContext ctx, @PathVariable UUID id, @RequestBody JsonNode body) {
		return service.update(ctx, id, reader.read(ctx, body));
	}

	/** Moves the entry to the trash (soft delete). */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(SessionContext ctx, @PathVariable UUID id) {
		service.moveToTrash(ctx, id);
	}

}
