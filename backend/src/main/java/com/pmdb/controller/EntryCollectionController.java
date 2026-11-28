package com.pmdb.controller;

import com.pmdb.controller.dto.collection.CollectionView;
import com.pmdb.controller.mapper.CollectionMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.CollectionService;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * An entry's collections (step 28, plan.md → Feature 20, "Endpoints"): {@code GET /api/entries/{id}/collections}, the
 * collections that exist for the session and directly hold the entry, by name (the entry page's Collections tab). An
 * entry the session can't see (hidden in normal mode, trashed, not existing) is a bare 404; an entry in only
 * collections the session can't see answers exactly like one in none (an empty list). The entry responses have no
 * collections property.
 */
@RestController
@RequestMapping("/api/entries/{id}/collections")
public class EntryCollectionController {

	private final CollectionService collections;

	private final CollectionMapper mapper;

	public EntryCollectionController(CollectionService collections, CollectionMapper mapper) {
		this.collections = collections;
		this.mapper = mapper;
	}

	@GetMapping
	public List<CollectionView> list(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toViews(ctx, collections.ofEntry(ctx, id));
	}

}
