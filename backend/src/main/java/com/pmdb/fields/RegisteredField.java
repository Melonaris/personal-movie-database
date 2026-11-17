package com.pmdb.fields;

import com.pmdb.model.field.AppliesTo;
import com.pmdb.model.field.FieldType;
import com.pmdb.model.field.Operator;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One field in the {@link FieldRegistry}: everything the edit form, the query builder, validation and the
 * field-state logic need to know about it.
 *
 * @param key API / search key
 * @param type declared type; COMPUTED for read-only computed fields
 * @param valueType the type of the values: equals {@code type}, except for COMPUTED fields, where it is the type of
 * the computed value (e.g. DATE for lastWatched). Operators and display follow the value type.
 * @param kind where the value lives
 * @param min inclusive minimum for NUMBER / DURATION, or null
 * @param max inclusive maximum for NUMBER / DURATION, or null
 * @param enumValues the allowed values for ENUM (or computed ENUM) fields, otherwise empty
 * @param needsInput from {@code field_definition}: whether an empty value creates a task (false for computed fields)
 * @param path JPA attribute path, e.g. {@code releaseDate} or {@code tags.name}; null for computed fields
 * @param javaField the entity field for COLUMN fields, otherwise null
 */
public record RegisteredField(String key, String label, FieldType type, FieldType valueType, Kind kind,
		AppliesTo appliesTo, boolean searchable, boolean required, boolean fullAccessOnly, Long min, Long max,
		List<String> enumValues, boolean needsInput, String path, Field javaField) {

	public enum Kind {
		/** a column on {@code entry}, declared with {@code @EntryField} */
		COLUMN,
		/** a link table (tags, genres), registered by hand */
		JOIN,
		/** read-only, computed from other tables, registered by hand; has no field_definition row */
		COMPUTED
	}

	public RegisteredField {
		Objects.requireNonNull(key);
		enumValues = List.copyOf(enumValues);
	}

	/** Whether the field is stored, i.e. has a {@code field_definition} row and a state. */
	public boolean stored() {
		return kind != Kind.COMPUTED;
	}

	public boolean readOnly() {
		return kind == Kind.COMPUTED;
	}

	/**
	 * Whether the field can be marked "unknown": nullable columns only. Required columns always have a value; tags,
	 * genres and computed values are simply empty when there is nothing.
	 */
	public boolean supportsUnknown() {
		return kind == Kind.COLUMN && !required;
	}

	/** The operators the search accepts for this field. Empty if the field is not searchable. */
	public List<Operator> operators() {
		if (!searchable) {
			return List.of();
		}
		List<Operator> ops = new ArrayList<>(valueType.comparisonOperators());
		if (kind == Kind.COMPUTED) {
			ops.add(Operator.HAS_VALUE);
		}
		else if (kind == Kind.JOIN) {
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

	public String widget() {
		return type.widget();
	}

	public String unknownDisplay() {
		return valueType.unknownDisplay();
	}

	RegisteredField withNeedsInput(boolean value) {
		return new RegisteredField(key, label, type, valueType, kind, appliesTo, searchable, required, fullAccessOnly,
				min, max, enumValues, value, path, javaField);
	}

	/** Reads the column value of a COLUMN field. */
	public Object get(Object entity) {
		requireColumn();
		try {
			return javaField.get(entity);
		}
		catch (IllegalAccessException e) {
			throw new IllegalStateException("Cannot read field " + key, e);
		}
	}

	/** Writes the column value of a COLUMN field. No validation: use FieldStateService. */
	void set(Object entity, Object value) {
		requireColumn();
		try {
			javaField.set(entity, value);
		}
		catch (IllegalAccessException e) {
			throw new IllegalStateException("Cannot write field " + key, e);
		}
	}

	private void requireColumn() {
		if (kind != Kind.COLUMN) {
			throw new IllegalStateException(key + " is not a column field");
		}
	}

	@Override
	public String toString() {
		return "RegisteredField[" + key + ", " + type + ", " + kind + "]";
	}

}
