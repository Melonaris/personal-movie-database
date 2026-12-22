package com.pmdb.model.enums;

/** Airing status of a series, from TMDB. */
public enum SeriesStatus {

	RETURNING, ENDED, CANCELED, IN_PRODUCTION;

	/** No more episodes are planned: ended or canceled (step 35: such a series leaves the daily episode check). */
	public boolean isFinished() {
		return this == ENDED || this == CANCELED;
	}

}
