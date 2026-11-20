package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.enums.EntryType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The season rules without Spring (review R39). */
class SeasonRulesTest {

	private static final List<SeasonInfo> THREE_SEASONS = List.of(new SeasonInfo(1, 8), new SeasonInfo(2, 8),
			new SeasonInfo(3, 8));

	@Test
	void seasonsAreForSeriesOnly() {
		Map<String, String> errors = new LinkedHashMap<>();
		SeasonRules.validate(EntryType.MOVIE, List.of(new SeasonInfo(1, 8)), errors);
		assertThat(errors).containsEntry("seasons", "Seasons do not apply to MOVIE");
	}

	@Test
	void seasonNumbersAreUnique() {
		Map<String, String> errors = new LinkedHashMap<>();
		SeasonRules.validate(EntryType.SERIES, List.of(new SeasonInfo(1, 8), new SeasonInfo(1, 6)), errors);
		assertThat(errors).containsEntry("seasons", "Season 1 is listed twice");
	}

	@Test
	void noSeasonsAndUniqueSeasonsAreFine() {
		Map<String, String> errors = new LinkedHashMap<>();
		SeasonRules.validate(EntryType.MOVIE, null, errors);
		SeasonRules.validate(EntryType.MOVIE, List.of(), errors);
		SeasonRules.validate(EntryType.SERIES, THREE_SEASONS, errors);
		assertThat(errors).isEmpty();
	}

	@Test
	void progressNeedsSeasonAndEpisodeTogether() {
		assertThatCode(() -> SeasonRules.checkProgress(THREE_SEASONS, null, null)).doesNotThrowAnyException();
		assertThat(progressErrors(THREE_SEASONS, 2, null)).containsOnlyKeys("currentEpisode");
		assertThat(progressErrors(THREE_SEASONS, null, 5)).containsOnlyKeys("currentSeason");
		assertThat(progressErrors(List.of(), -1, 0)).containsEntry("currentSeason", "must be at least 0")
			.containsEntry("currentEpisode", "must be at least 1");
	}

	@Test
	void progressMustFitTheSeasonData() {
		assertThatCode(() -> SeasonRules.checkProgress(THREE_SEASONS, 2, 8)).doesNotThrowAnyException();
		assertThat(progressErrors(THREE_SEASONS, 4, 1)).containsEntry("currentSeason", "Season 4 does not exist");
		assertThat(progressErrors(THREE_SEASONS, 2, 9)).containsEntry("currentEpisode",
				"Season 2 has only 8 episodes");
		// without season data any values are accepted
		assertThatCode(() -> SeasonRules.checkProgress(List.of(), 7, 99)).doesNotThrowAnyException();
	}

	@Test
	void progressCountsEpisodes() {
		// S2E5 of 8 · 13/24
		assertThat(SeasonRules.progress(THREE_SEASONS, 2, 5)).isEqualTo(new SeasonRules.Progress(8, 13, 24));
		assertThat(SeasonRules.progress(THREE_SEASONS, null, null)).isEqualTo(new SeasonRules.Progress(null, null, 24));
		assertThat(SeasonRules.progress(List.of(), 2, 5)).isEqualTo(new SeasonRules.Progress(null, null, null));
	}

	private static Map<String, String> progressErrors(List<SeasonInfo> seasons, Integer season, Integer episode) {
		try {
			SeasonRules.checkProgress(seasons, season, episode);
		}
		catch (FieldValidationException ex) {
			return ex.errors();
		}
		throw new AssertionError("expected a FieldValidationException");
	}

}
