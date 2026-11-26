package com.pmdb.exception;

/** An {@code @EntryField} is invalid, or two fields share a key. Stops startup. */
public class FieldMappingException extends IllegalStateException {

	public FieldMappingException(String message) {
		super(message);
	}

}
