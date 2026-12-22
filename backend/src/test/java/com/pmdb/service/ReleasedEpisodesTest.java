package com.pmdb.service;

import static com.pmdb.service.TestTmdb.episode;
import static com.pmdb.service.TestTmdb.listed;
import static com.pmdb.service.TestTmdb.season;
import static com.pmdb.service.TestTmdb.series;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.model.SeasonInfo;
import com.pmdb.model.tmdb.TmdbSeries;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** Step 35: which episodes of a TMDB series count (plan.md → Feature 26 "Which episodes count"). */
class ReleasedEpisodesTest {

	static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

	static final LocalDate YESTERDAY = TODAY.minusDays(1);

	static final LocalDate TOMORROW = TODAY.plusDays(1);

	static final LocalDate LONG_AGO = LocalDate.of(2020, 1, 1);

	final ReleasedEpisodes released = at("2026-12-22T10:00:00Z", "UTC");

	static ReleasedEpisodes at(String instant, String zone) {
		return new ReleasedEpisodes(Clock.fixed(Instant.parse(instant), ZoneId.of(zone)));
	}

	@Test
	void anEpisodeCountsFromTheDayAfterItsAirDate() {
		TmdbSeries s = series(null, null, season(1, YESTERDAY.minusDays(7), YESTERDAY, TODAY, TOMORROW));
		assertThat(released.seasons(s)).containsExactly(new SeasonInfo(1, 2));
		assertThat(at("2026-12-23T00:30:00Z", "UTC").seasons(s)).containsExactly(new SeasonInfo(1, 3));
	}

	@Test
	void todayIsTheServersDay() {
		TmdbSeries s = series(null, null, season(1, LONG_AGO, TODAY));
		assertThat(at("2026-12-22T23:30:00Z", "UTC").seasons(s)).containsExactly(new SeasonInfo(1, 1));
		assertThat(at("2026-12-22T23:30:00Z", "Europe/Berlin").seasons(s)).as("already the 23rd there")
			.containsExactly(new SeasonInfo(1, 2));
	}

	@Test
	void anEpisodeWithoutADateCountsOnlyBeforeAReleasedOne() {
		assertThat(released.seasons(series(null, null, season(1, LONG_AGO, null, YESTERDAY, null)))).as("in between, at the end")
			.containsExactly(new SeasonInfo(1, 3));
		assertThat(released.seasons(series(null, null, season(1, LONG_AGO, null, TOMORROW)))).as("before one to come")
			.containsExactly(new SeasonInfo(1, 1));
		assertThat(released.seasons(series(null, null, season(1, LONG_AGO, null), season(2, YESTERDAY, null))))
			.as("a later season counts as later")
			.containsExactly(new SeasonInfo(1, 2), new SeasonInfo(2, 1));
		assertThat(released.seasons(series(null, null, season(1, null, null)))).as("nothing is released").isEmpty();
	}

	@Test
	void theSpecialsAndSeasonsWithoutAReleasedEpisodeAreLeftOut() {
		assertThat(released.seasons(series(null, null, season(3, TOMORROW, null), season(0, YESTERDAY),
				season(2, YESTERDAY, TODAY), season(1, LONG_AGO, null), listed(4, 0))))
			.containsExactly(new SeasonInfo(1, 2), new SeasonInfo(2, 1));
		assertThat(released.seasons(series(null, null, season(0, YESTERDAY), season(1, LONG_AGO, null))))
			.as("a special is not a later episode")
			.containsExactly(new SeasonInfo(1, 1));
	}

	@Test
	void theDetailsAloneAreProofOnlyWhenTheLastEpisodeOfTheLastSeasonIsOut() {
		TmdbSeries over = series(episode(2, 8, YESTERDAY), null, listed(0, 3), listed(1, 10), listed(2, 8));
		assertThat(released.provenByDetails(over)).isTrue();
		assertThat(released.seasons(over)).containsExactly(new SeasonInfo(1, 10), new SeasonInfo(2, 8));
		assertThat(released.nothingDatedToCome(over)).isTrue();
		assertThat(released.provenByDetails(series(episode(2, 8, YESTERDAY), null, listed(1, 10), listed(2, 8), listed(3, 0))))
			.as("a season announced without episodes hides none")
			.isTrue();

		assertThat(released.provenByDetails(series(episode(2, 8, TODAY), null, listed(2, 8)))).as("airs today").isFalse();
		assertThat(released.provenByDetails(series(episode(2, 7, YESTERDAY), null, listed(2, 8)))).as("one more listed")
			.isFalse();
		assertThat(released.provenByDetails(series(episode(1, 8, YESTERDAY), null, listed(1, 8), listed(2, 8))))
			.as("a later season listed")
			.isFalse();
		assertThat(released.provenByDetails(series(episode(2, 8, YESTERDAY), episode(3, 1, null), listed(2, 8))))
			.as("one is next")
			.isFalse();
		assertThat(released.provenByDetails(series(null, null, listed(1, 8)))).isFalse();
		assertThat(released.provenByDetails(series(episode(1, 8, null), null, listed(1, 8)))).isFalse();
	}

	/** Announced episodes are never counted because nobody read the episodes. */
	@Test
	void withoutTheEpisodesAndWithoutProofThereIsNoCount() {
		TmdbSeries unread = series(null, null, listed(1, 8));
		assertThatThrownBy(() -> released.seasons(unread)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> released.nothingDatedToCome(unread)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void anEpisodeWithADateIsToComeUntilTheDayAfterIt() {
		assertThat(released.nothingDatedToCome(series(null, null, season(1, LONG_AGO, YESTERDAY, null)))).isTrue();
		assertThat(released.nothingDatedToCome(series(null, null, season(1, LONG_AGO, TODAY)))).isFalse();
		assertThat(released.nothingDatedToCome(series(null, null, season(1, LONG_AGO), season(2, TOMORROW)))).isFalse();
		assertThat(released.nothingDatedToCome(series(null, episode(2, 1, TOMORROW), season(1, LONG_AGO)))).isFalse();
	}

	@Test
	void aSeriesWithoutSeasonDataHasNoSeasons() {
		TmdbSeries none = new TmdbSeries(1, "x", null, null, null, null, null, null, null, null, null, null, null, null,
				null, null, null, null, null);
		assertThat(released.seasons(none)).isNull();
		assertThat(released.seasons(series(null, null))).isEmpty();
		assertThat(released.nothingDatedToCome(none)).isTrue();
	}

}
