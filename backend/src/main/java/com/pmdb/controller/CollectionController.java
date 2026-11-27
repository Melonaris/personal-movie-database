package com.pmdb.controller;

import com.pmdb.controller.dto.PageResponse;
import com.pmdb.controller.dto.collection.CollectionCreateRequest;
import com.pmdb.controller.dto.collection.CollectionDetailResponse;
import com.pmdb.controller.dto.collection.CollectionEntriesRequest;
import com.pmdb.controller.dto.collection.CollectionUpdateRequest;
import com.pmdb.controller.dto.collection.CollectionView;
import com.pmdb.controller.dto.entry.EntryView;
import com.pmdb.controller.mapper.CollectionMapper;
import com.pmdb.controller.mapper.EntryMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.model.enums.EntryType;
import com.pmdb.service.CollectionService;
import com.pmdb.service.EntryService;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Collections (step 28, plan.md → Feature 20, "Endpoints"). Every one takes the session: a collection that doesn't
 * exist for it (unknown, hidden in normal mode, or without a member it sees) answers with the bare 404 of an unknown
 * id; the same shapes in both modes apart from the full response's properties.
 * <ul>
 * <li>{@code GET /api/collections}: every collection that exists for the session, flat, by name</li>
 * <li>{@code GET /api/collections/{id}}: the collection, its parents, its sub-collections and its entry ids</li>
 * <li>{@code GET /api/collections/{id}/entries?type=&page=&size=}: one page of its live direct entries the session
 * sees, as the library returns them, by title (25 per page by default, 1 to 200)</li>
 * <li>{@code POST /api/collections} {@code {name, description?, parentIds?, entryIds?, childIds?, hidden?}}: 201 with
 * the new collection (at least one member, else 400 {@code members}; {@code hidden} for full sessions only, chosen
 * here and never changed; members, children and parents must fit it)</li>
 * <li>{@code PATCH /api/collections/{id}} {@code {name?, description?, parentIds?}}: the collection</li>
 * <li>{@code DELETE /api/collections/{id}}: deletes it, always a hard delete (204; entries stay, sub-collections stay
 * in their other parents or move to the top level; parents left empty go by the removal rule)</li>
 * <li>{@code PUT /api/collections/{id}/children/{childId}}: puts the child in (204; idempotent; 400 {@code child} for a
 * loop or, in full mode, a hidden and a normal collection)</li>
 * <li>{@code DELETE /api/collections/{id}/children/{childId}}: takes it out (204; idempotent; the parent may be deleted
 * by the removal rule)</li>
 * <li>{@code PUT /api/collections/{id}/entries/{entryId}}: puts the entry in (204; idempotent; 400 {@code entry} for a
 * hidden entry and a normal collection, full mode only)</li>
 * <li>{@code DELETE /api/collections/{id}/entries/{entryId}}: takes it out (204; idempotent; the collection may be
 * deleted by the removal rule)</li>
 * <li>{@code POST /api/collections/{id}/entries} {@code {entryIds}}: puts 1 to 200 entries in (204)</li>
 * </ul>
 * An entry's collections ({@code GET /api/entries/{id}/collections}) are in {@link EntryCollectionController}.
 */
@RestController
@RequestMapping("/api/collections")
public class CollectionController {

	private final CollectionService collections;

	private final CollectionMapper mapper;

	private final EntryService entries;

	private final EntryMapper entryMapper;

	public CollectionController(CollectionService collections, CollectionMapper mapper, EntryService entries,
			EntryMapper entryMapper) {
		this.collections = collections;
		this.mapper = mapper;
		this.entries = entries;
		this.entryMapper = entryMapper;
	}

	@GetMapping
	public List<CollectionView> list(SessionContext ctx) {
		return mapper.toViews(ctx, collections.list(ctx));
	}

	@GetMapping("/{id}")
	public CollectionDetailResponse get(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toDetail(ctx, collections.get(ctx, id));
	}

	@GetMapping("/{id}/entries")
	public PageResponse<EntryView> entries(SessionContext ctx, @PathVariable UUID id,
			@RequestParam(required = false) EntryType type, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "25") int size) {
		return entryMapper.toPage(ctx, entries.listInCollection(ctx, id, type, page, size));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public CollectionView create(SessionContext ctx, @RequestBody CollectionCreateRequest request) {
		return mapper.toView(ctx, collections.create(ctx, mapper.toNewCollection(ctx, request)));
	}

	@PatchMapping("/{id}")
	public CollectionView update(SessionContext ctx, @PathVariable UUID id,
			@RequestBody CollectionUpdateRequest request) {
		return mapper.toView(ctx, collections.update(ctx, id, mapper.toEdit(ctx, request)));
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(SessionContext ctx, @PathVariable UUID id) {
		collections.delete(ctx, id);
	}

	@PutMapping("/{id}/children/{childId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void addChild(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID childId) {
		collections.addChild(ctx, id, childId);
	}

	@DeleteMapping("/{id}/children/{childId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void removeChild(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID childId) {
		collections.removeChild(ctx, id, childId);
	}

	@PutMapping("/{id}/entries/{entryId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void addEntry(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID entryId) {
		collections.addEntry(ctx, id, entryId);
	}

	@DeleteMapping("/{id}/entries/{entryId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void removeEntry(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID entryId) {
		collections.removeEntry(ctx, id, entryId);
	}

	@PostMapping("/{id}/entries")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void addEntries(SessionContext ctx, @PathVariable UUID id, @RequestBody CollectionEntriesRequest request) {
		collections.addEntries(ctx, id, request.entryIds());
	}

}
