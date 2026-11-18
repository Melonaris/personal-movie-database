package com.pmdb.model.search;

import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.Operator;
import java.util.List;
import java.util.Objects;

/**
 * A filter tree that {@code SearchService} has checked: every field exists in the session's mode and is searchable,
 * every operator is one the field offers, and every value has the field's value type. {@code SpecificationBuilder}
 * turns it into a JPA Specification. Empty groups have been removed.
 */
public sealed interface CheckedFilter permits CheckedFilter.Group, CheckedFilter.Condition {

	/** AND / OR over at least one child. */
	record Group(GroupOperator op, List<CheckedFilter> children) implements CheckedFilter {

		public Group {
			Objects.requireNonNull(op);
			children = List.copyOf(children);
			if (children.isEmpty()) {
				throw new IllegalArgumentException("a checked group has at least one child");
			}
		}

	}

	/**
	 * One condition.
	 *
	 * @param values the converted values: none for HAS_VALUE / IS_UNKNOWN / IS_MISSING, two for BETWEEN (from, to),
	 * one or more for IN, exactly one otherwise. TEXT / LONG_TEXT / MULTI values are Strings, NUMBER / DURATION
	 * Integers, DATE LocalDates, BOOLEAN Booleans, ENUM the constant's name.
	 */
	record Condition(FieldMetadata field, Operator op, List<Object> values) implements CheckedFilter {

		public Condition {
			Objects.requireNonNull(field);
			Objects.requireNonNull(op);
			values = List.copyOf(values);
		}

		public Object value() {
			return values.getFirst();
		}

	}

}
