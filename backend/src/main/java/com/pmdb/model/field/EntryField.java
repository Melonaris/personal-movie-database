package com.pmdb.model.field;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares a user-facing field on {@code Entry}. This is the one place a stored column field is declared.
 * Every annotated field needs a {@code field_definition} row (same key and appliesTo), or the app refuses to
 * start. For everything else a new field needs, see docs/architecture.md, "Checklist: adding a new field".
 *
 * <pre>
 * &#64;EntryField(key = "rating", label = "Rating", type = FieldType.NUMBER, appliesTo = AppliesTo.ALL, min = 1, max = 10)
 * private Integer rating;
 * </pre>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface EntryField {

	/** API and search key, e.g. {@code releaseDate}. Must equal {@code field_definition.field_key}. */
	String key();

	String label();

	FieldType type();

	/** Must equal {@code field_definition.applies_to}. */
	AppliesTo appliesTo() default AppliesTo.ALL;

	/** Offered in the query builder. */
	boolean searchable() default true;

	/** NUMBER / DURATION only. {@code Long.MIN_VALUE} = no minimum. */
	long min() default Long.MIN_VALUE;

	/** NUMBER / DURATION only. {@code Long.MAX_VALUE} = no maximum. */
	long max() default Long.MAX_VALUE;

	/**
	 * The column is NOT NULL: the field always has a value, so it can be neither unknown nor missing (e.g. title,
	 * type).
	 */
	boolean required() default false;

	/** Only exists in full mode (the {@code hidden} flag). Normal mode never sees or writes it. */
	boolean fullAccessOnly() default false;

}
