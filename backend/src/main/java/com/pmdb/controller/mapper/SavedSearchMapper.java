package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.search.SavedSearchDefinition;
import com.pmdb.controller.dto.search.SavedSearchRequest;
import com.pmdb.controller.dto.search.SavedSearchResponse;
import com.pmdb.controller.dto.search.SearchRequest;
import com.pmdb.model.NewSavedSearch;
import com.pmdb.model.entity.SavedSearch;
import java.util.List;
import org.mapstruct.Mapper;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Saved search DTOs to and from the service's types. The filter and sort are stored as JSON text
 * ({@link SavedSearchDefinition}), so the service and the database never see a DTO. There is no {@code hidden}
 * property in any of this, in either mode. An abstract class (like {@code WatchMapper}) so that it can use the
 * {@link SearchMapper} and the JSON mapper.
 */
@Mapper
public abstract class SavedSearchMapper {

	@Autowired
	protected SearchMapper searchMapper;

	@Autowired
	protected JsonMapper json;

	public NewSavedSearch toNew(SavedSearchRequest request) {
		SearchRequest search = new SearchRequest(request.filter(), request.sort(), null, null);
		return new NewSavedSearch(request.name(), searchMapper.toQuery(search),
				json.writeValueAsString(new SavedSearchDefinition(request.filter(), request.sort())));
	}

	public SavedSearchResponse toResponse(SavedSearch saved) {
		try {
			SavedSearchDefinition definition = json.readValue(saved.getDefinition(), SavedSearchDefinition.class);
			return new SavedSearchResponse(saved.getId(), saved.getName(), definition.filter(), definition.sort());
		}
		catch (JacksonException e) {
			throw new IllegalStateException("A stored saved search can not be read", e);
		}
	}

	public List<SavedSearchResponse> toResponses(List<SavedSearch> saved) {
		return saved.stream().map(this::toResponse).toList();
	}

}
