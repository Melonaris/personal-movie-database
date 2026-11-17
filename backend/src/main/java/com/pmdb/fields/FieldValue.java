package com.pmdb.fields;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.model.field.FieldState;

/**
 * The API shape of one field, used for reads and writes alike: {@code {"state":"KNOWN","value":1998}},
 * {@code {"state":"UNKNOWN"}} or {@code {"state":"MISSING"}}.
 * <p>
 * On writes, KNOWN sets a value (a null or blank value counts as clearing it), UNKNOWN marks the field unknown and
 * MISSING clears it.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FieldValue(FieldState state, Object value) {

	public static final FieldValue UNKNOWN = new FieldValue(FieldState.UNKNOWN, null);

	public static final FieldValue MISSING = new FieldValue(FieldState.MISSING, null);

	public static FieldValue known(Object value) {
		return new FieldValue(FieldState.KNOWN, value);
	}

}
