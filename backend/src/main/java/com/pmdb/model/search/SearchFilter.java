package com.pmdb.model.search;

import com.pmdb.model.field.Operator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The filter tree of a search as the client sent it, not yet checked: field keys and operators are unverified and
 * values are raw JSON values (String, Number, Boolean, List). {@code SearchService} checks it against the field
 * metadata of the session's mode and turns it into a {@link CheckedFilter}.
 */
public sealed interface SearchFilter permits SearchFilter.Group, SearchFilter.Condition {

	/** AND / OR over the children; null children = no children. Children may contain nulls (raw JSON). */
	record Group(GroupOperator op, List<SearchFilter> children) implements SearchFilter {

		public Group {
			children = children == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(children));
		}

	}

	/** {@code field cmp value}; the value is absent for the field-state operators. */
	record Condition(String field, Operator cmp, Object value) implements SearchFilter {
	}

}
