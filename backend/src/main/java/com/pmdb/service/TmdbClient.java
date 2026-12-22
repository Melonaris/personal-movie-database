package com.pmdb.service;

import com.pmdb.exception.NotFoundException;
import com.pmdb.exception.TmdbUnavailableException;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.properties.TmdbProperties;
import com.pmdb.model.tmdb.TmdbMovie;
import com.pmdb.model.tmdb.TmdbSearchPage;
import com.pmdb.model.tmdb.TmdbSeason;
import com.pmdb.model.tmdb.TmdbSeries;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The TMDB v3 API, proxied so the key never reaches the browser. Asks in English ({@code language=en-US}); responses
 * are cached (Caffeine, see CacheConfig), one cache per mode, errors are not.
 * <p>
 * Errors: an id TMDB doesn't know is a {@link NotFoundException} (a bare 404); no key, a rejected key, a TMDB outage or
 * a timeout is a {@link TmdbUnavailableException} (503). The token travels only in the {@code Authorization: Bearer}
 * header; log lines and messages never contain it (nor a request URL).
 */
@Service
public class TmdbClient {

	/*
	 * The cache names, one per kind and mode (see CacheConfig and spring.cache.cache-names in application.yml). They
	 * live here, not in config/, so the service layer doesn't depend on config/ (review R26).
	 */

	public static final String TMDB_SEARCH_NORMAL = "tmdb-search-normal";

	public static final String TMDB_SEARCH_FULL = "tmdb-search-full";

	public static final String TMDB_MOVIE_NORMAL = "tmdb-movie-normal";

	public static final String TMDB_MOVIE_FULL = "tmdb-movie-full";

	public static final String TMDB_SERIES_NORMAL = "tmdb-series-normal";

	public static final String TMDB_SERIES_FULL = "tmdb-series-full";

	/** Step 33: TMDB's recommendations for a title (the entry page's Similar tab). */
	public static final String TMDB_RECS_NORMAL = "tmdb-recs-normal";

	public static final String TMDB_RECS_FULL = "tmdb-recs-full";

	/** The video languages the details request asks for (step 16): English, then none. */
	static final String VIDEO_LANGUAGES = "en,null";

	/** TMDB appends at most this many {@code season/<n>} to one request (step 35). */
	static final int SEASONS_PER_REQUEST = 20;

	private static final Logger log = LoggerFactory.getLogger(TmdbClient.class);

	private final TmdbProperties properties;

	private final ReleasedEpisodes releasedEpisodes;

	private final JsonMapper json;

	private final RestClient http;

	public TmdbClient(TmdbProperties properties, RestClient.Builder builder, ReleasedEpisodes releasedEpisodes,
			JsonMapper json) {
		this.properties = properties;
		this.releasedEpisodes = releasedEpisodes;
		this.json = json;
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build());
		requests.setReadTimeout(properties.readTimeout());
		RestClient.Builder b = builder.clone().baseUrl(properties.baseUrl()).requestFactory(requests);
		if (properties.configured()) {
			b.defaultHeader("Authorization", "Bearer " + properties.apiKey().strip());
		}
		this.http = b.build();
	}

	/** Whether an API key is configured at all. */
	public boolean configured() {
		return properties.configured();
	}

	/**
	 * TMDB search for movies or tv shows, first page only. {@code fullAccess} picks the session's mode's cache (see
	 * CacheConfig) and TMDB's {@code include_adult}: only full mode asks for adult titles. In normal mode a result
	 * TMDB flags {@code adult} is dropped even if TMDB sends one, so normal mode never sees an adult title.
	 */
	@Caching(cacheable = {
			@Cacheable(cacheNames = TMDB_SEARCH_NORMAL, key = "#type.name() + ':' + #query",
					condition = "!#fullAccess"),
			@Cacheable(cacheNames = TMDB_SEARCH_FULL, key = "#type.name() + ':' + #query",
					condition = "#fullAccess") })
	public TmdbSearchPage search(boolean fullAccess, EntryType type, String query) {
		String path = type == EntryType.MOVIE ? "/search/movie" : "/search/tv";
		TmdbSearchPage page = get(TmdbSearchPage.class,
				u -> u.path(path).queryParam("query", query).queryParam("include_adult", fullAccess));
		return fullAccess ? page : page.withoutAdult();
	}

	/**
	 * TMDB's recommendations for a movie ({@code GET /movie/{id}/recommendations}) or a tv show
	 * ({@code GET /tv/{id}/recommendations}), first page only (step 33, plan.md → Feature 24). A recommendation has the
	 * fields of a search result, so the search's record reads it. {@code fullAccess} picks the mode's cache (key
	 * {@code type:id}); in normal mode a result TMDB flags {@code adult} is dropped, as in {@link #search}. An id TMDB
	 * doesn't know is TMDB's 404 ({@link NotFoundException}), never cached.
	 */
	@Caching(cacheable = {
			@Cacheable(cacheNames = TMDB_RECS_NORMAL, key = "#type.name() + ':' + #tmdbId", condition = "!#fullAccess"),
			@Cacheable(cacheNames = TMDB_RECS_FULL, key = "#type.name() + ':' + #tmdbId", condition = "#fullAccess") })
	public TmdbSearchPage recommendations(boolean fullAccess, EntryType type, int tmdbId) {
		String path = (type == EntryType.MOVIE ? "/movie/" : "/tv/") + tmdbId + "/recommendations";
		TmdbSearchPage page = get(TmdbSearchPage.class, u -> u.path(path));
		return fullAccess ? page : page.withoutAdult();
	}

	/**
	 * {@code GET /movie/{id}} with its cast, videos and keywords ({@code append_to_response=credits,videos,keywords},
	 * steps 13, 16 and 34: one request for the details, the cast, the trailer and the keywords, so the preview, the diff,
	 * the genre linking and {@code addCast} share it); {@code fullAccess} picks
	 * the mode's cache. In normal mode a movie TMDB flags {@code adult} doesn't exist (see {@link #notAdultUnlessFull}),
	 * and neither does its cast.
	 */
	@Caching(cacheable = {
			@Cacheable(cacheNames = TMDB_MOVIE_NORMAL, key = "#id", condition = "!#fullAccess"),
			@Cacheable(cacheNames = TMDB_MOVIE_FULL, key = "#id", condition = "#fullAccess") })
	public TmdbMovie movie(boolean fullAccess, int id) {
		TmdbMovie movie = get(TmdbMovie.class,
				u -> withVideos(u.path("/movie/" + id), "credits"));
		return notAdultUnlessFull(fullAccess, movie, movie.adult());
	}

	/**
	 * {@code GET /tv/{id}}, including its seasons and airing status and the cast of all seasons
	 * and its videos and keywords ({@code append_to_response=aggregate_credits,videos,keywords}, steps 13, 16 and 34);
	 * {@code fullAccess} picks the mode's cache. In normal mode
	 * a tv show TMDB flags {@code adult} doesn't exist (see {@link #notAdultUnlessFull}), and neither does its cast.
	 * <p>
	 * Step 35: unless the details prove that everything is released, the seasons carry their episodes (more requests, see
	 * {@link #withEpisodes}); all of it is one cached answer.
	 */
	@Caching(cacheable = {
			@Cacheable(cacheNames = TMDB_SERIES_NORMAL, key = "#id", condition = "!#fullAccess"),
			@Cacheable(cacheNames = TMDB_SERIES_FULL, key = "#id", condition = "#fullAccess") })
	public TmdbSeries series(boolean fullAccess, int id) {
		TmdbSeries series = get(TmdbSeries.class,
				u -> withVideos(u.path("/tv/" + id), "aggregate_credits"));
		return withEpisodes(notAdultUnlessFull(fullAccess, series, series.adult()));
	}

	/**
	 * A tv show as TMDB has it now, past the caches (step 35: the daily check must see today's answer and warm no
	 * session's cache): its details without the cast, videos and keywords, and its episodes like {@link #series}. Adult
	 * titles are read as well; nothing of this answers a session.
	 */
	public TmdbSeries currentSeries(int id) {
		return withEpisodes(get(TmdbSeries.class, u -> u.path("/tv/" + id)));
	}

	/**
	 * The series with the episodes of every season that has some, from {@code season/<n>} appended to the details
	 * request, at most {@link #SEASONS_PER_REQUEST} per request; unchanged when the details alone prove that everything is
	 * released ({@link ReleasedEpisodes#provenByDetails}). A failed request, or an answer without one of the seasons,
	 * fails the whole lookup: a half count is never used.
	 */
	private TmdbSeries withEpisodes(TmdbSeries series) {
		List<Integer> numbers = ReleasedEpisodes.seasonsWithEpisodes(series)
			.stream()
			.map(TmdbSeason::seasonNumber)
			.distinct()
			.toList();
		if (numbers.isEmpty() || releasedEpisodes.provenByDetails(series)) {
			return series;
		}
		Map<Integer, TmdbSeason> read = new HashMap<>();
		for (int from = 0; from < numbers.size(); from += SEASONS_PER_REQUEST) {
			List<Integer> part = numbers.subList(from, Math.min(from + SEASONS_PER_REQUEST, numbers.size()));
			String appended = String.join(",", part.stream().map(n -> "season/" + n).toList());
			JsonNode body = get(JsonNode.class,
					u -> u.path("/tv/" + series.id()).queryParam("append_to_response", appended));
			for (Integer number : part) {
				TmdbSeason season = season(body.get("season/" + number));
				if (season == null || season.episodes() == null) {
					log.warn("TMDB left out a season it was asked for");
					throw new TmdbUnavailableException("TMDB sent an incomplete answer");
				}
				read.put(number, season);
			}
		}
		List<TmdbSeason> seasons = new ArrayList<>();
		for (TmdbSeason s : series.seasons()) {
			seasons.add(s != null && s.hasEpisodes() ? s.withEpisodes(read.get(s.seasonNumber()).episodes()) : s);
		}
		return series.withSeasons(seasons);
	}

	/** An appended {@code season/<n>}; null when it is missing or unreadable. */
	private TmdbSeason season(JsonNode node) {
		try {
			return node == null || !node.isObject() ? null : json.treeToValue(node, TmdbSeason.class);
		}
		catch (JacksonException e) {
			return null;
		}
	}

	/**
	 * Appends the cast, the videos (step 16) and the keywords (step 34) to a details request. TMDB filters appended videos
	 * by {@code language}; {@code include_video_language} widens that to English plus videos without a language
	 * (plan.md → Feature 7).
	 */
	private static UriBuilder withVideos(UriBuilder u, String credits) {
		return u.queryParam("append_to_response", credits + ",videos,keywords")
			.queryParam("include_video_language", VIDEO_LANGUAGES);
	}

	/**
	 * In normal mode an adult title answers exactly like an id TMDB doesn't know: the same {@link NotFoundException}
	 * (so the preview's bare 404, the diff's and the genre linking's 400 {@code tmdbId}), nothing logged, and nothing
	 * cached, like TMDB's 404. Every TMDB title the app reads goes through here.
	 */
	private static <T> T notAdultUnlessFull(boolean fullAccess, T title, Boolean adult) {
		if (!fullAccess && Boolean.TRUE.equals(adult)) {
			throw new NotFoundException();
		}
		return title;
	}

	private <T> T get(Class<T> type, Function<UriBuilder, UriBuilder> uri) {
		if (!properties.configured()) {
			throw new TmdbUnavailableException("TMDB is not configured (no API key). Add the entry by hand.");
		}
		try {
			T body = http.get()
				.uri(u -> uri.apply(u).queryParam("language", properties.language()).build())
				.retrieve()
				.body(type);
			if (body == null) {
				throw new TmdbUnavailableException("TMDB sent an empty answer");
			}
			return body;
		}
		catch (HttpStatusCodeException e) {
			HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
			if (status == HttpStatus.NOT_FOUND) {
				throw new NotFoundException();
			}
			// only the status: the exception message may contain the response body, the URL is never logged
			log.warn("TMDB request failed with status {}", e.getStatusCode().value());
			if (status == HttpStatus.UNAUTHORIZED || status == HttpStatus.FORBIDDEN) {
				throw new TmdbUnavailableException("TMDB rejected the API key");
			}
			throw new TmdbUnavailableException("TMDB answered with an error (" + e.getStatusCode().value() + ")");
		}
		catch (RestClientException e) {
			// the message of an I/O error may contain the URL: log the type only
			log.warn("TMDB request failed: {}", e.getClass().getSimpleName());
			throw new TmdbUnavailableException("TMDB is not reachable right now");
		}
	}

}
