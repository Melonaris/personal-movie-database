package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.controller.dto.search.FilterNode;
import com.pmdb.controller.dto.search.SearchRequest;
import com.pmdb.controller.mapper.SearchMapper;
import com.pmdb.controller.mapper.SearchMapperImpl;
import com.pmdb.model.field.Operator;
import com.pmdb.model.search.GroupOperator;
import com.pmdb.model.search.SearchFilter;
import com.pmdb.model.search.SearchQuery;
import com.pmdb.model.search.SortDirection;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** The search request DTO: polymorphic tree by deduction, and the mapping to the model query. */
class SearchRequestTest {

	static final ObjectMapper JSON = JsonMapper.builder().build();

	final SearchMapper mapper = new SearchMapperImpl();

	static final String PLAN_EXAMPLE = """
			{ "filter": { "op": "AND", "children": [
			    { "field": "type", "cmp": "EQ", "value": "SERIES" },
			    { "op": "OR", "children": [
			        { "field": "releaseDate", "cmp": "GTE", "value": "2015-01-01" },
			        { "field": "genre", "cmp": "IN", "value": ["Sci-Fi","Drama"] } ] },
			    { "field": "watchthroughStatus", "cmp": "EQ", "value": "ABANDONED" } ] },
			  "sort": [{ "field": "releaseDate", "dir": "DESC" }], "page": 0, "size": 50 }
			""";

	@Test
	void thePlansExampleDeserializesIntoGroupsAndConditions() {
		SearchRequest request = JSON.readValue(PLAN_EXAMPLE, SearchRequest.class);
		FilterNode.Group root = (FilterNode.Group) request.filter();
		assertThat(root.op()).isEqualTo(GroupOperator.AND);
		assertThat(root.children()).hasSize(3);
		assertThat(root.children().get(0)).isEqualTo(new FilterNode.Condition("type", Operator.EQ, "SERIES"));
		FilterNode.Group or = (FilterNode.Group) root.children().get(1);
		assertThat(or.op()).isEqualTo(GroupOperator.OR);
		assertThat(or.children().get(1)).isEqualTo(new FilterNode.Condition("genre", Operator.IN, List.of("Sci-Fi", "Drama")));

		SearchQuery query = mapper.toQuery(request);
		SearchFilter.Group modelRoot = (SearchFilter.Group) query.filter();
		assertThat(modelRoot.children().get(2))
			.isEqualTo(new SearchFilter.Condition("watchthroughStatus", Operator.EQ, "ABANDONED"));
		assertThat(((SearchFilter.Group) modelRoot.children().get(1)).op()).isEqualTo(GroupOperator.OR);
		assertThat(query.sort()).containsExactly(new SearchQuery.Sort("releaseDate", SortDirection.DESC));
		assertThat(query.page()).isZero();
		assertThat(query.size()).isEqualTo(50);
	}

	@Test
	void aConditionWithoutValueAndAnEmptyRequestWork() {
		FilterNode node = JSON.readValue("{\"field\":\"description\",\"cmp\":\"IS_MISSING\"}", FilterNode.class);
		assertThat(node).isEqualTo(new FilterNode.Condition("description", Operator.IS_MISSING, null));
		SearchQuery empty = mapper.toQuery(JSON.readValue("{}", SearchRequest.class));
		assertThat(empty.filter()).isNull();
		assertThat(empty.sort()).isEmpty();
		assertThat(mapper.toQuery(null).filter()).isNull();
		SearchFilter.Group group = (SearchFilter.Group) mapper
			.toFilter(JSON.readValue("{\"op\":\"OR\"}", FilterNode.class));
		assertThat(group.children()).isEmpty();
	}

	@Test
	void aNodeThatIsNeitherIsUnreadable() {
		assertThatThrownBy(() -> JSON.readValue("{\"foo\":1}", FilterNode.class)).isInstanceOf(JacksonException.class);
		assertThatThrownBy(() -> JSON.readValue("{\"field\":\"title\",\"cmp\":\"LIKE\"}", FilterNode.class))
			.isInstanceOf(JacksonException.class);
	}

}
