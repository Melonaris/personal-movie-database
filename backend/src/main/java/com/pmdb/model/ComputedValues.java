package com.pmdb.model;

import com.pmdb.model.enums.WatchthroughStatus;
import java.time.LocalDate;

/**
 * The read-only computed fields of one entry; null = no data (MISSING).
 *
 * @param lastWatched latest watch event (movies)
 * @param seasonCount number of {@code series_season} rows (series)
 * @param totalEpisodes sum of their episode counts (series)
 * @param watchthroughStatus the IN_PROGRESS watchthrough, otherwise the most recently created one (series)
 */
public record ComputedValues(LocalDate lastWatched, Integer seasonCount, Integer totalEpisodes,
		WatchthroughStatus watchthroughStatus) {

	public static final ComputedValues NONE = new ComputedValues(null, null, null, null);

}
