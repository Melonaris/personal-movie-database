package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.search.FilterNode;
import com.pmdb.controller.dto.search.SearchRequest;
import com.pmdb.model.search.SearchFilter;
import com.pmdb.model.search.SearchQuery;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * The search request DTO → the unchecked model query. Only the shape changes; fields, operators and values are checked
 * by {@code SearchService}. Written by hand (default methods): the tree is a sealed type.
 */
@Mapper
public interface SearchMapper {

	default SearchQuery toQuery(SearchRequest request) {
		if (request == null) {
			return new SearchQuery(null, List.of(), null, null);
		}
		List<SearchQuery.Sort> sort = request.sort() == null ? null
				: request.sort().stream().map(s -> s == null ? null : new SearchQuery.Sort(s.field(), s.dir())).toList();
		return new SearchQuery(toFilter(request.filter()), sort, request.page(), request.size());
	}

	default SearchFilter toFilter(FilterNode node) {
		return switch (node) {
			case null -> null;
			case FilterNode.Group g -> new SearchFilter.Group(g.op(),
					g.children() == null ? null : g.children().stream().map(this::toFilter).toList());
			case FilterNode.Condition c -> new SearchFilter.Condition(c.field(), c.cmp(), c.value());
		};
	}

}
