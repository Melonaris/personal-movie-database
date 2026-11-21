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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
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
 * data, a series with an announced season without episodes, a movie with one actor in two credits). 5xx, faults and timeouts are WireMock settings in {@code mappings/}, not files.</li>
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

	/** The cast appended to a movie's details (step 13, {@code TmdbClient.movie}). */
	static final String MOVIE_CAST = "append_to_response=credits";

	/** The cast of all seasons appended to a tv show's details (step 13, {@code TmdbClient.series}). */
	static final String SERIES_CAST = "append_to_response=aggregate_credits";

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
		write(edge.resolve("movie-550000.json"), empty, token);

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
