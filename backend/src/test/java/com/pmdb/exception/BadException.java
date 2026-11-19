package com.pmdb.exception;

import com.pmdb.model.field.FieldType;

/** An exception type that depends on the model; only used by ArchitectureTest.theRulesCatchViolations, never instantiated. */
@SuppressWarnings("unused")
public class BadException extends RuntimeException {

	FieldType type;

}
