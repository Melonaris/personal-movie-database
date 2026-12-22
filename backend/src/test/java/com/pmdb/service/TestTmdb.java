package com.pmdb.service;

import com.pmdb.model.tmdb.TmdbEpisode;
import com.pmdb.model.tmdb.TmdbSeason;
import com.pmdb.model.tmdb.TmdbSeries;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/** What the TMDB tests without a Spring context share: the release rule, a JSON mapper and hand-made series. */
final class TestTmdb {

	static final ReleasedEpisodes RELEASED = new ReleasedEpisodes(Clock.systemDefaultZone());

	static final JsonMapper JSON = JsonMapper.builder().build();

	private TestTmdb() {
	}

	/** An episode; {@code airDate} null = without a date. */
	static TmdbEpisode episode(int season, int number, LocalDate airDate) {
		return new TmdbEpisode(season, number, airDate == null ? null : airDate.toString());
	}

	/** A season with its episodes read, numbered from 1 in the order of their dates given. */
	static TmdbSeason season(int number, LocalDate... airDates) {
		List<TmdbEpisode> episodes = new java.util.ArrayList<>();
		for (LocalDate date : airDates) {
			episodes.add(episode(number, episodes.size() + 1, date));
		}
		return new TmdbSeason(number, airDates.length, null, null, episodes);
	}

	/** A season as the details list it: only the episode count. */
	static TmdbSeason listed(int number, int episodeCount) {
		return new TmdbSeason(number, episodeCount, null, null, null);
	}

	static TmdbSeries series(TmdbEpisode last, TmdbEpisode next, TmdbSeason... seasons) {
		return new TmdbSeries(1, "x", null, null, null, null, null, null, Arrays.asList(seasons), null, null, null, null,
				null, null, null, null, last, next);
	}

}
