package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Re-records the TMDB fixtures in {@code src/test/resources/wiremock/tmdb/__files/} from the <b>real</b> TMDB. Opt-in
 * only: it needs {@code TMDB_LIVE_TEST=true} <i>and</i> {@code TMDB_RECORD=true}, so a live test run never rewrites
 * the fixtures by accident:
 *
 * <pre>
 * TMDB_LIVE_TEST=true TMDB_RECORD=true ./mvnw test -Dtest=TmdbFixtureRecorder
 * </pre>
 *
 * <ul>
 * <li>{@code recorded/}: response bodies exactly as TMDB sent them (pretty-printed). Only bodies are stored, never
 * request or response headers, so the token can't end up in a file; every body is also checked for the token and for
 * any JWT-shaped string before it is written ({@code FixtureSecretsTest} checks the folder again in every run).</li>
 * <li>{@code edge/}: edge cases derived from the recordings (a movie TMDB knows nothing about, a series without season
 * data, a series with an announced season without episodes, a movie with one actor in two credits; step 16: the
 * trailer pick with one video, only teasers, only Vimeo, several trailers, a trailer without a language; step 34: a
 * movie and a series with made-up keywords and their edge cases, 990400 and 990003). 5xx, faults and timeouts are
 * WireMock settings in {@code mappings/}, not files.</li>
 * </ul>
 * The stub mappings in {@code mappings/} are hand-written and stay as they are; they match the {@code Authorization:
 * Bearer} header, never a literal token. After re-recording, the tests that check exact values may need updating
 * (TMDB's data changes over time).
 */
@EnabledIfEnvironmentVariable(named = TmdbLive.FLAG, matches = "true")
@EnabledIfEnvironmentVariable(named = "TMDB_RECORD", matches = "true")
class TmdbFixtureRecorder {

	static final Path FILES = Path.of("src", "test", "resources", "wiremock", "tmdb", "__files");

	/** An id TMDB has no movie for. */
	static final int NONEXISTENT_ID = 999999999;

	/** The cast and the videos appended to a movie's details and the keywords (steps 13, 16 and 34, {@code TmdbClient.movie}). */
	static final String MOVIE_CAST = "append_to_response=credits,videos,keywords&include_video_language=en,null";

	/** The cast of all seasons and the videos appended to a tv show's details and the keywords (steps 13, 16 and 34, {@code TmdbClient.series}). */
	static final String SERIES_CAST = "append_to_response=aggregate_credits,videos,keywords&include_video_language=en,null";

	record Recording(String path, String query, int expectedStatus, String file) {
	}

	static final List<Recording> RECORDINGS = List.of(
			new Recording("/search/movie", "query=Heat&include_adult=false", 200, "search-movie-heat.json"),
			new Recording("/search/movie", "query=The Lord of the Rings&include_adult=false", 200,
					"search-movie-lotr.json"),
			new Recording("/search/movie", "query=xqzvw nothing matches this&include_adult=false", 200,
					"search-empty.json"),
			new Recording("/search/tv", "query=Breaking Bad&include_adult=false", 200, "search-tv-breaking-bad.json"),
			new Recording("/search/tv", "query=The Last of Us&include_adult=false", 200, "search-tv-last-of-us.json"),
			// the details with their cast (step 13), exactly as TmdbClient asks for them
			new Recording("/movie/949", MOVIE_CAST, 200, "movie-949.json"),
			new Recording("/movie/120", MOVIE_CAST, 200, "movie-120.json"),
			new Recording("/tv/1396", SERIES_CAST, 200, "tv-1396.json"),
			new Recording("/tv/100088", SERIES_CAST, 200, "tv-100088.json"),
			// step 13: an actor in several roles as one "A / B / C" text (Peter Sellers), and animated titles with voice
			// roles: a movie (Toy Story; also "Shark / Rocky Gibraltar (voice)") and a small series with episode counts
			// and actors with several roles (Over the Garden Wall, 10 episodes)
			new Recording("/movie/935", MOVIE_CAST, 200, "movie-935.json"),
			new Recording("/movie/862", MOVIE_CAST, 200, "movie-862.json"),
			new Recording("/tv/61617", SERIES_CAST, 200, "tv-61617.json"),
			new Recording("/movie/" + NONEXISTENT_ID, MOVIE_CAST, 404, "error-404.json"));

	final JsonMapper json = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

	final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	@Test
	void recordTheFixturesFromTheRealTmdb() throws Exception {
		String token = TmdbLive.token();
		Path recorded = Files.createDirectories(FILES.resolve("recorded"));
		Path edge = Files.createDirectories(FILES.resolve("edge"));

		for (Recording r : RECORDINGS) {
			write(recorded.resolve(r.file()), fetch(r, "Bearer " + token, r.expectedStatus()), token);
		}
		// a rejected token: TMDB's real 401 body
		write(recorded.resolve("error-401.json"),
				fetch(new Recording("/movie/949", "", 401, "error-401.json"), "Bearer not-a-valid-token", 401), token);

		// derived edge cases
		ObjectNode empty = (ObjectNode) json.readTree(Files.readString(recorded.resolve("movie-949.json")));
		empty.put("id", 550000);
		empty.put("title", "Untitled Short");
		empty.put("original_title", "Untitled Short");
		empty.put("release_date", "");
		empty.put("overview", "");
		empty.putNull("poster_path");
		empty.putNull("backdrop_path");
		empty.put("runtime", 0);
		empty.putArray("genres");
		empty.put("imdb_id", "");
		empty.putObject("credits").putArray("cast");
		empty.withObject("credits").putArray("crew");
		empty.putObject("videos").putArray("results");
		write(edge.resolve("movie-550000.json"), empty, token);

		// step 16: the trailer pick (plan.md → Feature 7), derived from Heat's videos (one official English trailer
		// among featurettes and clips, as recorded)
		ObjectNode heat = (ObjectNode) json.readTree(Files.readString(recorded.resolve("movie-949.json")));
		ArrayNode heatVideos = heat.withObject("videos").withArray("results");
		ObjectNode heatTrailer = null;
		List<JsonNode> others = new java.util.ArrayList<>();
		for (JsonNode v : heatVideos) {
			if (v.get("type").asString().equals("Trailer")) {
				assertThat(heatTrailer).as("Heat has one trailer").isNull();
				heatTrailer = (ObjectNode) v;
			}
			else {
				others.add(v);
			}
		}
		assertThat(heatTrailer).as("Heat's trailer in movie-949").isNotNull();
		write(edge.resolve("movie-990300.json"), withVideos(heat, 990300, "Heat (one video)", heatTrailer), token);
		ObjectNode teaser = heatTrailer.deepCopy().put("type", "Teaser");
		write(edge.resolve("movie-990301.json"),
				withVideos(heat, 990301, "Heat (only teasers)", Stream.concat(Stream.of(teaser), others.stream()).toArray(JsonNode[]::new)), token);
		ObjectNode vimeo = heatTrailer.deepCopy().put("site", "Vimeo").put("key", "76979871");
		write(edge.resolve("movie-990302.json"),
				withVideos(heat, 990302, "Heat (only a Vimeo trailer)", Stream.concat(Stream.of(vimeo), others.stream()).toArray(JsonNode[]::new)), token);
		write(edge.resolve("movie-990303.json"), withVideos(heat, 990303, "Heat (several trailers)",
				video(heatTrailer, "unofficNew1", "Trailer", false, "en", "2024-01-01T00:00:00.000Z"),
				video(heatTrailer, "officialNul", "Trailer", true, null, "2023-01-01T00:00:00.000Z"),
				video(heatTrailer, "officialOld", "Trailer", true, "en", "2010-01-01T00:00:00.000Z"),
				video(heatTrailer, "officialEn1", "Trailer", true, "en", "2014-07-09T00:02:53.000Z"),
				video(heatTrailer, "bad key!", "Trailer", true, "en", "2025-01-01T00:00:00.000Z"),
				video(heatTrailer, "teaserNewer", "Teaser", true, "en", "2026-01-01T00:00:00.000Z")), token);
		write(edge.resolve("movie-990304.json"), withVideos(heat, 990304, "Heat (a trailer without a language)",
				video(heatTrailer, "noLanguage1", "Trailer", false, null, "2020-01-01T00:00:00.000Z")), token);

		// step 13: TMDB writes an actor's characters into one "A / B" text today; the other form (one person, two
		// credits) is derived from Dr. Strangelove: Peter Sellers' credit split into two credits, the second one with
		// two characters again and a later billing order
		ObjectNode twoCredits = (ObjectNode) json.readTree(Files.readString(recorded.resolve("movie-935.json")));
		twoCredits.put("id", 990200);
		twoCredits.put("title", "Dr. Strangelove (two credits of one actor)");
		twoCredits.put("original_title", "Dr. Strangelove (two credits of one actor)");
		var cast = twoCredits.withObject("credits").withArray("cast");
		ObjectNode sellers = (ObjectNode) cast.get(0);
		assertThat(sellers.get("character").asString()).as("Peter Sellers' credit in movie-935")
			.isEqualTo("Group Capt. Lionel Mandrake / President Merkin Muffley / Dr. Strangelove");
		ObjectNode second = sellers.deepCopy();
		sellers.put("character", "Group Capt. Lionel Mandrake");
		second.put("character", "President Merkin Muffley / Dr. Strangelove");
		second.put("credit_id", "990200000000000000000002");
		second.put("order", 5);
		cast.add(second);
		write(edge.resolve("movie-990200.json"), twoCredits, token);

		ObjectNode noSeasons = (ObjectNode) json.readTree(Files.readString(recorded.resolve("tv-1396.json")));
		noSeasons.put("id", 990001);
		noSeasons.put("name", "Breaking Bad (no season data)");
		noSeasons.remove("seasons");
		noSeasons.remove("number_of_seasons");
		noSeasons.remove("number_of_episodes");
		noSeasons.remove("last_episode_to_air");
		noSeasons.put("status", "");
		write(edge.resolve("tv-990001.json"), noSeasons, token);

		ObjectNode announced = (ObjectNode) json.readTree(Files.readString(recorded.resolve("tv-100088.json")));
		announced.put("id", 990002);
		announced.put("name", "The Last of Us (next season announced)");
		ObjectNode next = announced.withArray("seasons").addObject();
		next.put("air_date", "");
		next.put("episode_count", 0);
		next.put("id", 990002);
		next.put("name", "Next season");
		next.put("overview", "");
		next.putNull("poster_path");
		next.put("season_number", announced.withArray("seasons").size());
		next.put("vote_average", 0);
		write(edge.resolve("tv-990002.json"), announced, token);

		// step 34: the keywords' edge cases (plan.md → Feature 25), made-up keywords on Heat and Breaking Bad: more than
		// the 15 the frontend shows, a name with spaces around it, a case duplicate, a repeated id, no id, no name
		ObjectNode keywordsMovie = (ObjectNode) json.readTree(Files.readString(recorded.resolve("movie-949.json")));
		keywordsMovie.put("id", 990400);
		keywordsMovie.put("title", "Heat (keywords)");
		keywordsMovie.put("original_title", "Heat (keywords)");
		ArrayNode movieKeywords = keywordsMovie.putObject("keywords").putArray("keywords");
		for (Object[] k : KEYWORDS_MOVIE) {
			keyword(movieKeywords, (Integer) k[0], (String) k[1]);
		}
		write(edge.resolve("movie-990400.json"), keywordsMovie, token);

		ObjectNode keywordsSeries = (ObjectNode) json.readTree(Files.readString(recorded.resolve("tv-1396.json")));
		keywordsSeries.put("id", 990003);
		keywordsSeries.put("name", "Breaking Bad (keywords)");
		ArrayNode seriesKeywords = keywordsSeries.putObject("keywords").putArray("results");
		for (Object[] k : KEYWORDS_SERIES) {
			keyword(seriesKeywords, (Integer) k[0], (String) k[1]);
		}
		write(edge.resolve("tv-990003.json"), keywordsSeries, token);
	}

	/** Step 34: the made-up keywords of movie 990400 (TMDB id, name; null = absent). */
	static final Object[][] KEYWORDS_MOVIE = { { 990401, "heist" }, { 990402, "los angeles, california" },
			{ 990403, "detective" }, { 990404, "bank robbery" }, { 990405, "  shootout  " }, { 990406, "Heist" },
			{ 990401, "heist again" }, { null, "no id" }, { 990409, "" }, { 990410, null }, { 990411, "obsession" },
			{ 990412, "cat and mouse" }, { 990413, "career criminal" }, { 990414, "neo-noir" }, { 990415, "police" },
			{ 990416, "betrayal" }, { 990417, "crime epic" }, { 990418, "showdown" }, { 990419, "airport" },
			{ 990420, "loneliness" }, { 990421, "professional thief" }, { 990422, "partner" }, { 990423, "night" },
			{ 990424, "remake" } };

	/** Step 34: the made-up keywords of series 990003 (TMDB id, name). */
	static final Object[][] KEYWORDS_SERIES = { { 990451, "drug dealer" }, { 990452, "chemistry teacher" },
			{ 990453, "new mexico" }, { 990454, "DRUG DEALER" }, { 990455, "cancer" } };

	private static void keyword(ArrayNode list, Integer id, String name) {
		ObjectNode k = list.addObject();
		if (id != null) {
			k.put("id", id);
		}
		if (name != null) {
			k.put("name", name);
		}
	}

	/** A copy of {@code title} with another id and title and only these videos. */
	private static ObjectNode withVideos(ObjectNode title, int id, String name, JsonNode... videos) {
		ObjectNode copy = title.deepCopy();
		copy.put("id", id);
		copy.put("title", name);
		copy.put("original_title", name);
		ArrayNode results = copy.putObject("videos").putArray("results");
		for (JsonNode v : videos) {
			results.add(v);
		}
		return copy;
	}

	/** A video like {@code template} with these values (a null language is TMDB's "no language"). */
	private static ObjectNode video(ObjectNode template, String key, String type, boolean official, String language,
			String publishedAt) {
		ObjectNode v = template.deepCopy();
		v.put("key", key).put("type", type).put("official", official).put("published_at", publishedAt);
		v.put("id", "990300" + key.replace(" ", "").replace("!", ""));
		if (language == null) {
			v.putNull("iso_639_1");
		}
		else {
			v.put("iso_639_1", language);
		}
		return v;
	}

	private JsonNode fetch(Recording r, String authorization, int expectedStatus)
			throws IOException, InterruptedException {
		String query = r.query().isEmpty() ? "" : encode(r.query()) + "&";
		URI uri = URI.create(TmdbLive.BASE_URL + r.path() + "?" + query + "language=en-US");
		HttpRequest request = HttpRequest.newBuilder(uri)
			.header("Authorization", authorization)
			.header("Accept", "application/json")
			.timeout(Duration.ofSeconds(20))
			.GET()
			.build();
		HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
		assertThat(response.statusCode()).as(r.path()).isEqualTo(expectedStatus);
		return json.readTree(response.body());
	}

	/** Encodes the values of {@code a=b&c=d} (keys are plain). */
	private static String encode(String query) {
		StringBuilder b = new StringBuilder();
		for (String pair : query.split("&")) {
			int eq = pair.indexOf('=');
			if (!b.isEmpty()) {
				b.append('&');
			}
			b.append(pair, 0, eq + 1)
				.append(URLEncoder.encode(pair.substring(eq + 1), StandardCharsets.UTF_8).replace("+", "%20"));
		}
		return b.toString();
	}

	/** Writes one sanitized body; refuses anything that contains the token or looks like a JWT. */
	private void write(Path file, JsonNode body, String token) throws IOException {
		String text = json.writeValueAsString(body).replace("\r\n", "\n") + "\n";
		if (text.contains(token) || TmdbLive.JWT.matcher(text).find()) {
			throw new IllegalStateException("Refusing to write " + file.getFileName() + ": it contains a token");
		}
		Files.writeString(file, text, StandardCharsets.UTF_8);
	}

}
