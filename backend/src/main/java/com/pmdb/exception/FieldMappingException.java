package com.pmdb.exception;

/** The fields in code don't match {@code field_definition}, or an {@code @EntryField} is invalid. Stops startup. */
public class FieldMappingException extends IllegalStateException {

	public FieldMappingException(String message) {
		super(message);
	}

}
