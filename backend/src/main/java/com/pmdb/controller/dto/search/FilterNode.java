package com.pmdb.controller.dto.search;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.pmdb.model.field.Operator;
import com.pmdb.model.search.GroupOperator;
import java.util.List;

/**
 * One node of the search filter tree: a {@link Group} ({@code {"op": "AND", "children": [...]}}) or a
 * {@link Condition} ({@code {"field": "releaseDate", "cmp": "GTE", "value": "2015-01-01"}}). Jackson tells them apart
 * by their properties ({@code DEDUCTION}): {@code op} / {@code children} make a group, {@code field} / {@code cmp} /
 * {@code value} a condition. Field keys, operators and values are checked by the service against the field metadata.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.DEDUCTION)
@JsonSubTypes({ @JsonSubTypes.Type(FilterNode.Group.class), @JsonSubTypes.Type(FilterNode.Condition.class) })
public sealed interface FilterNode permits FilterNode.Group, FilterNode.Condition {

	/** AND / OR over the children. */
	record Group(GroupOperator op, List<FilterNode> children) implements FilterNode {
	}

	/**
	 * {@code field cmp value}. The value is a JSON value of the field's type: a string, number or boolean; a list of
	 * two for BETWEEN ({@code [from, to]}, inclusive), a list for IN, absent for HAS_VALUE / IS_UNKNOWN / IS_MISSING.
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	record Condition(String field, Operator cmp, Object value) implements FilterNode {
	}

}
