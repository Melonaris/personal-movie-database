package com.pmdb.model.field;

import com.pmdb.model.enums.EntryType;

/** Which entry types a field belongs to. */
public enum AppliesTo {
	MOVIE, SERIES, ALL;

	public boolean appliesTo(EntryType type) {
		return this == ALL || name().equals(type.name());
	}

}
