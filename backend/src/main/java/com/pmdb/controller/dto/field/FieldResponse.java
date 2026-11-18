package com.pmdb.controller.dto.field;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.model.field.FieldType;
import com.pmdb.model.field.Operator;
import java.util.List;

/**
 * One field as {@code GET /api/fields} returns it. Everything the edit form, the preview and the query builder need.
 * Deliberately has no property that tells whether a field is full-access-only: normal mode just doesn't get those
 * fields.
 *
 * @param type the declared type (COMPUTED for computed fields)
 * @param valueType the type of the values; operators, widgets and formatting follow it
 * @param readOnly computed fields can't be written
 * @param required always has a value: no "unknown" checkbox, can't be cleared
 * @param needsInput an empty value creates a task, and the create form asks for it
 * @param supportsUnknown whether the "unknown" checkbox is offered
 * @param min inclusive minimum (NUMBER / DURATION), or absent
 * @param max inclusive maximum (NUMBER / DURATION), or absent
 * @param options allowed values of ENUM fields, otherwise empty
 * @param operators search operators; empty if not searchable
 * @param sortable whether a search can sort by it
 * @param widget input widget, e.g. text, textarea, number, date, duration, select, boolean, chips, readonly
 * @param unknownDisplay how an UNKNOWN value is shown, e.g. "unknown" or "–"
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FieldResponse(String key, String label, FieldType type, FieldType valueType, AppliesTo appliesTo,
		boolean readOnly, boolean required, boolean needsInput, boolean supportsUnknown, boolean searchable, Long min,
		Long max, List<Option> options, List<Operator> operators, boolean sortable, String widget,
		String unknownDisplay) {

	/** An allowed ENUM value with its display label, e.g. WANT_TO_WATCH / "Want to watch". */
	public record Option(String value, String label) {
	}

}
