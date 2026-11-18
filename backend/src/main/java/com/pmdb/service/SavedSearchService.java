package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.NewSavedSearch;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.SavedSearch;
import com.pmdb.repository.SavedSearchRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saved searches: a name plus the filter and sort of the search endpoint. A search is checked for the session's mode
 * when it is saved ({@link SearchService#check}), exactly like a search that is run, so a normal session can never
 * store one that names the {@code hidden} field. A search belongs to the mode it was created in (see
 * {@code VisibilitySpecs.savedSearchVisibleTo}): normal mode never lists or deletes one made in full mode, and one it
 * can not see is a {@link NotFoundException}, like a nonexistent id. Names are not unique (a conflict could only ever
 * reveal something).
 */
@Service
@Transactional
public class SavedSearchService {

	public static final int MAX_NAME = 100;

	private final SavedSearchRepository savedSearches;

	private final SearchService search;

	public SavedSearchService(SavedSearchRepository savedSearches, SearchService search) {
		this.savedSearches = savedSearches;
		this.search = search;
	}

	@Transactional(readOnly = true)
	public List<SavedSearch> list(SessionContext ctx) {
		return savedSearches.findAllVisible(ctx);
	}

	/** Checks the name and the search (400 keyed by position, like the search) and saves it for the session's mode. */
	public SavedSearch create(SessionContext ctx, NewSavedSearch input) {
		String name = input.name() == null ? "" : input.name().strip();
		if (name.isEmpty() || name.length() > MAX_NAME) {
			throw new FieldValidationException("name",
					name.isEmpty() ? "is required" : "must have at most " + MAX_NAME + " characters");
		}
		search.check(ctx, input.query());
		return savedSearches.save(new SavedSearch(name, input.definition(), ctx.fullAccess()));
	}

	public void delete(SessionContext ctx, UUID id) {
		if (!savedSearches.deleteVisible(ctx, id)) {
			throw new NotFoundException();
		}
	}

}
