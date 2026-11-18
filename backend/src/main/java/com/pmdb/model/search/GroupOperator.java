package com.pmdb.model.search;

/** How the children of a search group combine. */
public enum GroupOperator {
	/** every child matches */
	AND,
	/** at least one child matches */
	OR
}
