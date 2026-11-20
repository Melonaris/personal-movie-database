package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryInput;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.enums.EntryType;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The season rules, in one place for the entry, watchthrough and import services: seasons are for series with unique
 * numbers, progress must fit the season data, and the episode counts for "S2E5 of 8 · 13/24 episodes". Works on
 * {@link SeasonInfo} values, whether they come from {@code series_season} rows, a request or an import file.
 */
final class SeasonRules {

	private SeasonRules() {
	}

	/**
	 * Where a watchthrough stands in episodes; null when it can't be known (no season data, or no progress yet).
	 *
	 * @param inSeason episodes in the current season
	 * @param watched episodes up to and including the current one (all earlier seasons count in full)
	 * @param total episodes of the whole series
	 */
	record Progress(Integer inSeason, Integer watched, Integer total) {
	}

	/** Seasons are for series only, with unique season numbers. Null or empty is always fine. */
	static void validate(EntryType type, List<SeasonInfo> seasons, Map<String, String> errors) {
		if (seasons == null || seasons.isEmpty()) {
			return;
		}
		if (type != EntryType.SERIES) {
			errors.put(EntryInput.SEASONS, "Seasons do not apply to " + type);
			return;
		}
		Set<Integer> numbers = new HashSet<>();
		for (SeasonInfo s : seasons) {
			if (!numbers.add(s.seasonNumber())) {
				errors.put(EntryInput.SEASONS, "Season " + s.seasonNumber() + " is listed twice");
				return;
			}
		}
	}

	/**
	 * Season and episode go together. With season data the season must exist and the episode must not exceed its
	 * episode count (S2E5 needs a season 2 with at least 5 episodes); without season data any values are accepted.
	 *
	 * @throws FieldValidationException with {@code currentSeason} / {@code currentEpisode} errors
	 */
	static void checkProgress(List<SeasonInfo> seasons, Integer season, Integer episode) {
		if (season == null && episode == null) {
			return;
		}
		Map<String, String> errors = new LinkedHashMap<>();
		if (season == null) {
			errors.put("currentSeason", "is required with currentEpisode");
		}
		else if (season < 0) {
			errors.put("currentSeason", "must be at least 0");
		}
		if (episode == null) {
			errors.put("currentEpisode", "is required with currentSeason");
		}
		else if (episode < 1) {
			errors.put("currentEpisode", "must be at least 1");
		}
		if (errors.isEmpty() && !seasons.isEmpty()) {
			SeasonInfo s = seasons.stream().filter(r -> r.seasonNumber() == season).findFirst().orElse(null);
			if (s == null) {
				errors.put("currentSeason", "Season " + season + " does not exist");
			}
			else if (episode > s.episodeCount()) {
				errors.put("currentEpisode", "Season " + season + " has only " + s.episodeCount() + " episodes");
			}
		}
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
	}

	/** The episode numbers of a progress, where the season data allows. */
	static Progress progress(List<SeasonInfo> seasons, Integer season, Integer episode) {
		if (seasons.isEmpty()) {
			return new Progress(null, null, null);
		}
		int total = seasons.stream().mapToInt(SeasonInfo::episodeCount).sum();
		if (season == null || episode == null) {
			return new Progress(null, null, total);
		}
		Integer inSeason = seasons.stream()
			.filter(s -> s.seasonNumber() == season)
			.map(SeasonInfo::episodeCount)
			.findFirst()
			.orElse(null);
		int before = seasons.stream()
			.filter(s -> s.seasonNumber() < season)
			.mapToInt(SeasonInfo::episodeCount)
			.sum();
		return new Progress(inSeason, before + episode, total);
	}

}
