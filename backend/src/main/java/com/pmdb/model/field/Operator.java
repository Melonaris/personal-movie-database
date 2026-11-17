package com.pmdb.model.field;

/**
 * Search operators. The field-state operators replace a plain IS_NULL, which would mix up "unknown" and
 * "missing". Comparisons only ever see real values.
 */
public enum Operator {

	EQ, NEQ, LT, LTE, GT, GTE, BETWEEN,
	/** case-insensitive substring (ILIKE) */
	CONTAINS, IN,
	/** the field has a real value */
	HAS_VALUE,
	/** null with an unknown marker */
	IS_UNKNOWN,
	/** null without an unknown marker */
	IS_MISSING;

}
