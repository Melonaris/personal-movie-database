package com.pmdb.model.field;

/**
 * The state of one field of one entry, combined from the column and the unknown marker.
 * <ul>
 * <li>KNOWN: the field has a value (never a marker)</li>
 * <li>UNKNOWN: null with a marker in {@code entry_unknown_field} (you confirmed it's unknown)</li>
 * <li>MISSING: null without a marker; creates a task if the field has {@code needs_input}</li>
 * </ul>
 */
public enum FieldState {
	KNOWN, UNKNOWN, MISSING
}
