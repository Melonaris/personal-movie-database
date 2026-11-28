package com.pmdb.model.field;

import static com.pmdb.model.field.Operator.BETWEEN;
import static com.pmdb.model.field.Operator.CONTAINS;
import static com.pmdb.model.field.Operator.EQ;
import static com.pmdb.model.field.Operator.GT;
import static com.pmdb.model.field.Operator.GTE;
import static com.pmdb.model.field.Operator.IN;
import static com.pmdb.model.field.Operator.LT;
import static com.pmdb.model.field.Operator.LTE;
import static com.pmdb.model.field.Operator.NEQ;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Field types. Each type defines its comparison operators, its input widget and its "unknown" display.
 * The field-state operators (HAS_VALUE, IS_UNKNOWN, IS_MISSING) are added per field by {@link FieldMetadata},
 * because they depend on whether the field can be empty or unknown at all.
 */
public enum FieldType {

	TEXT("text", "unknown", List.of(EQ, NEQ, CONTAINS, IN), Set.of(String.class)),
	LONG_TEXT("textarea", "unknown", List.of(CONTAINS), Set.of(String.class)),
	/** Whole numbers, with optional min / max. */
	NUMBER("number", "–", List.of(EQ, NEQ, LT, LTE, GT, GTE, BETWEEN, IN), Set.of(Integer.class, int.class)),
	DATE("date", "–", List.of(EQ, NEQ, LT, LTE, GT, GTE, BETWEEN), Set.of(LocalDate.class)),
	/** Minutes, with optional min / max. */
	DURATION("duration", "–", List.of(EQ, NEQ, LT, LTE, GT, GTE, BETWEEN), Set.of(Integer.class, int.class)),
	/** One of a Java enum's constants. */
	ENUM("select", "unknown", List.of(EQ, NEQ, IN), Set.of()),
	BOOLEAN("boolean", "unknown", List.of(EQ), Set.of(Boolean.class, boolean.class)),
	/** A set of labels (tags, genres): EQ = has this one, NEQ = doesn't have it, IN = has any of them. */
	MULTI("chips", "unknown", List.of(EQ, NEQ, IN), Set.of()),
	/**
	 * One row of another table named by its name (step 15: the composer): EQ / NEQ / IN compare the name ignoring case.
	 */
	REFERENCE("reference", "unknown", List.of(EQ, NEQ, IN), Set.of()),
	/**
	 * An ordered list of rows of another table, each named by its name (step 20: a movie's directors, a series'
	 * creators): IN = names any of them, ignoring case. Not sortable (a list, like tags).
	 */
	REFERENCE_LIST("reference-list", "unknown", List.of(IN), Set.of()),
	/**
	 * A trailer key (step 16, Dailymotion since step 29). Written as a YouTube or Dailymotion link (or a bare YouTube
	 * key), stored as the key: the bare YouTube key or {@code dailymotion:<id>} ({@code TrailerLinks}); not searchable
	 * by value.
	 */
	TRAILER("trailer", "unknown", List.of(), Set.of(String.class)),
	/** Read-only, computed from other tables. Its operators and display come from the field's value type. */
	COMPUTED("readonly", "–", List.of(), Set.of());

	private final String widget;

	private final String unknownDisplay;

	private final List<Operator> comparisonOperators;

	private final Set<Class<?>> javaTypes;

	FieldType(String widget, String unknownDisplay, List<Operator> comparisonOperators, Set<Class<?>> javaTypes) {
		this.widget = widget;
		this.unknownDisplay = unknownDisplay;
		this.comparisonOperators = comparisonOperators;
		this.javaTypes = javaTypes;
	}

	/** The input widget the frontend renders for this type. */
	public String widget() {
		return widget;
	}

	/** What the frontend shows for an UNKNOWN value, e.g. "unknown" for text, "–" for a date or number. */
	public String unknownDisplay() {
		return unknownDisplay;
	}

	public List<Operator> comparisonOperators() {
		return comparisonOperators;
	}

	/** Whether an {@code @EntryField} of this type may sit on a Java field of the given type. */
	public boolean acceptsJavaType(Class<?> javaType) {
		if (this == ENUM) {
			return javaType.isEnum();
		}
		return javaTypes.contains(javaType);
	}

	/** Types that can sit on an entity column; MULTI, REFERENCE, REFERENCE_LIST and COMPUTED are registered by hand. */
	public boolean isColumnType() {
		return this != MULTI && this != REFERENCE && this != REFERENCE_LIST && this != COMPUTED;
	}

	public boolean isNumeric() {
		return this == NUMBER || this == DURATION;
	}

}
