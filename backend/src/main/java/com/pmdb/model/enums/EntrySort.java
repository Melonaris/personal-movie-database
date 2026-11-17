package com.pmdb.model.enums;

/** Sort orders of the entry list. */
public enum EntrySort {
	/** title A-Z (case-insensitive) */
	TITLE,
	/** newest first */
	CREATED,
	/** recently changed first */
	UPDATED,
	/** newest release first, entries without a date last */
	RELEASE_DATE
}
