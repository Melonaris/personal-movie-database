package com.pmdb.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

import com.github.tomakehurst.wiremock.WireMockServer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/**
 * A made-up series on the WireMock TMDB as the daily episode check (step 35) reads it: the plain details and its
 * appended seasons, with air dates relative to today. {@link #publish} again after a change = the next day's answer.
 */
final class TmdbSeriesStub {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final int id;

	private final Map<Integer, List<LocalDate>> seasons = new TreeMap<>();

	private String status = "Returning Series";

	TmdbSeriesStub(int id) {
		this.id = id;
	}

	TmdbSeriesStub status(String status) {
		this.status = status;
		return this;
	}

	/** Sets a season's episodes by air date (null = none), numbered from 1. */
	TmdbSeriesStub season(int number, LocalDate... airDates) {
		seasons.put(number, new ArrayList<>(java.util.Arrays.asList(airDates)));
		return this;
	}

	/** Sets a season with {@code count} episodes that are long out. */
	TmdbSeriesStub releasedSeason(int number, int count) {
		return season(number, java.util.stream.IntStream.range(0, count)
			.mapToObj(i -> LocalDate.of(2010 + number, 1, 1).plusDays(i))
			.toArray(LocalDate[]::new));
	}

	TmdbSeriesStub publish(WireMockServer tmdb) {
		Map<String, Object> details = new LinkedHashMap<>();
		details.put("id", id);
		details.put("name", "Made up");
		details.put("status", status);
		details.put("seasons", seasons.entrySet()
			.stream()
			.map(s -> Map.of("season_number", s.getKey(), "episode_count", s.getValue().size()))
			.toList());
		tmdb.stubFor(get(urlPathEqualTo("/3/tv/" + id)).atPriority(1)
			.withQueryParam("append_to_response", absent())
			.willReturn(okJson(JSON.writeValueAsString(details))));

		Map<String, Object> withSeasons = new LinkedHashMap<>(details);
		List<Integer> asked = seasons.entrySet()
			.stream()
			.filter(s -> s.getKey() > 0 && !s.getValue().isEmpty())
			.map(Map.Entry::getKey)
			.toList();
		for (Integer number : asked) {
			List<Map<String, Object>> episodes = new ArrayList<>();
			for (LocalDate date : seasons.get(number)) {
				Map<String, Object> episode = new LinkedHashMap<>();
				episode.put("season_number", number);
				episode.put("episode_number", episodes.size() + 1);
				episode.put("air_date", date == null ? null : date.toString());
				episodes.add(episode);
			}
			withSeasons.put("season/" + number, Map.of("season_number", number, "episodes", episodes));
		}
		if (!asked.isEmpty()) {
			tmdb.stubFor(get(urlPathEqualTo("/3/tv/" + id)).atPriority(1)
				.withQueryParam("append_to_response",
						equalTo(asked.stream().map(n -> "season/" + n).collect(Collectors.joining(","))))
				.willReturn(okJson(JSON.writeValueAsString(withSeasons))));
		}
		return this;
	}

}
