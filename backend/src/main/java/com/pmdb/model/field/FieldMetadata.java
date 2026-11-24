package com.pmdb.model.field;

import com.pmdb.model.enums.EntryType;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Everything the edit form, the query builder, validation and the field-state logic need to know about one field.
 * Metadata only: it never reads or writes entity values.
 *
 * @param key API / search key, e.g. {@code releaseDate}
 * @param type declared type; COMPUTED for read-only computed fields
 * @param valueType the type of the values: equals {@code type}, except for COMPUTED fields, where it is the type of
 * the computed value (e.g. DATE for lastWatched). Operators and display follow the value type.
 * @param kind where the value lives
 * @param required the column is NOT NULL: the field always has a value (title, type)
 * @param fullAccessOnly only exists in full mode (the {@code hidden} flag)
 * @param min inclusive minimum for NUMBER / DURATION, or null
 * @param max inclusive maximum for NUMBER / DURATION, or null
 * @param enumValues the allowed values for ENUM (or computed ENUM) fields, otherwise empty
 * @param needsInput from {@code field_definition}: whether an empty value creates a task (false for computed fields)
 * @param path JPA attribute path, e.g. {@code releaseDate} or {@code tags.name}; null for computed fields
 */
public record FieldMetadata(String key, String label, FieldType type, FieldType valueType, FieldKind kind,
		AppliesTo appliesTo, boolean searchable, boolean required, boolean fullAccessOnly, Long min, Long max,
		List<String> enumValues, boolean needsInput, String path) {

	public FieldMetadata {
		Objects.requireNonNull(key);
		enumValues = List.copyOf(enumValues);
	}

	/** Whether the field is stored, i.e. has a {@code field_definition} row and a state of its own. */
	public boolean stored() {
		return kind == FieldKind.COLUMN || kind == FieldKind.JOIN || kind == FieldKind.REFERENCE
				|| kind == FieldKind.REFERENCE_LIST;
	}

	public boolean readOnly() {
		return kind == FieldKind.COMPUTED || kind == FieldKind.SEARCH;
	}

	/**
	 * Whether the field only exists for the search (step 13, decision D2: {@code actor}): no value of the entry, no
	 * field state, not in forms, detail rows, tasks, export or sorting.
	 */
	public boolean searchOnly() {
		return kind == FieldKind.SEARCH;
	}

	/** Whether the entry has a state for this field ({@code fieldStates}): every field but the search-only ones. */
	public boolean hasState() {
		return kind != FieldKind.SEARCH;
	}

	/**
	 * Whether an empty value of this field is an open task: stored fields with {@code needs_input = true}. Required
	 * columns (type, title) always have a value, so they never count.
	 */
	public boolean createsTask() {
		return stored() && needsInput && !required;
	}

	public boolean appliesTo(EntryType entryType) {
		return appliesTo.appliesTo(entryType);
	}

	/**
	 * Whether the field can be marked "unknown": nullable columns only. Required columns always have a value; tags,
	 * genres and computed values are simply empty when there is nothing.
	 */
	public boolean supportsUnknown() {
		return kind == FieldKind.COLUMN && !required;
	}

	/**
	 * The collection of {@code Entry} a label or reference-list field lives in: the part of the path before the dot
	 * ({@code "tags.name"} → {@code "tags"}, {@code "directors.name"} → {@code "directors"}).
	 *
	 * @throws IllegalStateException for a field that is not a JOIN (label) or REFERENCE_LIST field
	 */
	public String labelCollection() {
		if (kind != FieldKind.JOIN && kind != FieldKind.REFERENCE_LIST) {
			throw new IllegalStateException("field " + key + " is not a label or reference-list field");
		}
		return path.substring(0, path.indexOf('.'));
	}

	/** The operators the search accepts for this field. Empty if the field is not searchable. */
	public List<Operator> operators() {
		if (!searchable) {
			return List.of();
		}
		List<Operator> ops = new ArrayList<>(valueType.comparisonOperators());
		if (kind == FieldKind.COMPUTED) {
			ops.add(Operator.HAS_VALUE);
		}
		else if (kind == FieldKind.JOIN || kind == FieldKind.SEARCH || kind == FieldKind.REFERENCE
				|| kind == FieldKind.REFERENCE_LIST) {
			ops.add(Operator.HAS_VALUE);
			ops.add(Operator.IS_MISSING);
		}
		else if (!required) {
			ops.add(Operator.HAS_VALUE);
			ops.add(Operator.IS_UNKNOWN);
			ops.add(Operator.IS_MISSING);
		}
		return List.copyOf(ops);
	}

	/**
	 * Whether a search can sort by this field: searchable columns with a single, orderable value (not LONG_TEXT), and
	 * references (by the name they point to). Tags, genres, reference lists (step 20) and computed fields can't be sorted
	 * by.
	 */
	public boolean sortable() {
		return searchable && (kind == FieldKind.COLUMN && type != FieldType.LONG_TEXT || kind == FieldKind.REFERENCE);
	}

	public String widget() {
		return type.widget();
	}

	public String unknownDisplay() {
		return valueType.unknownDisplay();
	}

	public FieldMetadata withNeedsInput(boolean value) {
		return new FieldMetadata(key, label, type, valueType, kind, appliesTo, searchable, required, fullAccessOnly, min,
				max, enumValues, value, path);
	}

}
