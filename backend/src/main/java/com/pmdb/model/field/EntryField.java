package com.pmdb.model.field;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares a user-facing field on {@code Entry}. This is the one place a stored column field is declared, and the
 * place its configuration lives: {@link #needsInput()} decides whether an empty value creates a task, and takes effect
 * on the next start, with no migration. For everything else a new field needs, see docs/architecture.md, "Checklist:
 * adding a new field".
 *
 * <pre>
 * &#64;EntryField(key = "budget", label = "Budget", type = FieldType.NUMBER, appliesTo = AppliesTo.MOVIE, min = 0,
 * 		needsInput = true)
 * private Integer budget;
 * </pre>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface EntryField {

	/** API and search key, e.g. {@code releaseDate}. Unique across all fields. */
	String key();

	String label();

	FieldType type();

	/** The entry types the field applies to. */
	AppliesTo appliesTo() default AppliesTo.ALL;

	/**
	 * Whether an empty value is an open task ("needs input"): the field is missing on an entry until it has a value or
	 * an unknown marker. Default false, since an empty value is normal for most fields (poster, TMDB id, trailer,
	 * hidden). Required columns never create a task, whatever this says.
	 */
	boolean needsInput() default false;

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
