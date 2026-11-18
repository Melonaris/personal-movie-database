package com.pmdb.controller;

import com.pmdb.controller.dto.search.SavedSearchRequest;
import com.pmdb.controller.dto.search.SavedSearchResponse;
import com.pmdb.controller.mapper.SavedSearchMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.SavedSearchService;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Saved searches: a name plus the filter and sort of {@code POST /api/entries/search}. A search belongs to the mode it
 * was created in: normal mode never sees or deletes one made in full mode (a bare 404, like a nonexistent id).
 * <ul>
 * <li>{@code GET /api/saved-searches}: the session's saved searches, by name</li>
 * <li>{@code POST /api/saved-searches} with a {@link SavedSearchRequest}: checked like a search that is run (400
 * {@code {"errors": {position: message}}})</li>
 * <li>{@code DELETE /api/saved-searches/{id}}</li>
 * </ul>
 * A saved search is run by sending its filter and sort to the search endpoint.
 */
@RestController
@RequestMapping("/api/saved-searches")
public class SavedSearchController {

	private final SavedSearchService savedSearches;

	private final SavedSearchMapper mapper;

	public SavedSearchController(SavedSearchService savedSearches, SavedSearchMapper mapper) {
		this.savedSearches = savedSearches;
		this.mapper = mapper;
	}

	@GetMapping
	public List<SavedSearchResponse> list(SessionContext ctx) {
		return mapper.toResponses(savedSearches.list(ctx));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public SavedSearchResponse create(SessionContext ctx, @RequestBody SavedSearchRequest request) {
		return mapper.toResponse(savedSearches.create(ctx, mapper.toNew(request)));
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(SessionContext ctx, @PathVariable UUID id) {
		savedSearches.delete(ctx, id);
	}

}
