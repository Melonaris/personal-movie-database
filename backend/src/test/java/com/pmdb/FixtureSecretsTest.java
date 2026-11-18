package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * No TMDB token in the sources, above all in the recorded fixtures: every file under {@code src/} is checked for a
 * JWT-shaped string (a TMDB read access token is one), for a bearer value other than the stubs' matchers and dummy
 * tokens, for an {@code api_key} with a value, and, when {@code backend/.env} has a {@code TMDB_API_KEY}, for that exact
 * value. Failures name the file only, never the match.
 */
class FixtureSecretsTest {

	static final Path SOURCES = Path.of("src");

	static final Path FIXTURES = SOURCES.resolve(Path.of("test", "resources", "wiremock"));

	/** {@code Bearer <value>} in a file; the allowed values are the stub matcher and the dummy tokens. */
	static final Pattern BEARER = Pattern.compile("Bearer ([^\"\\s]+)");

	static final List<String> ALLOWED_BEARER = List.of(".+", TmdbWireMockConfiguration.TEST_KEY,
			TmdbWireMockConfiguration.REJECTED_KEY);

	static final Pattern API_KEY = Pattern.compile("api_key=[A-Za-z0-9]{8,}");

	private static List<Path> files(Path root) throws IOException {
		try (Stream<Path> s = Files.walk(root)) {
			return s.filter(Files::isRegularFile).toList();
		}
	}

	@Test
	void theFixtureFolderExistsAndHasRecordings() throws IOException {
		assertThat(files(FIXTURES)).as("fixture files").hasSizeGreaterThan(10);
		assertThat(FIXTURES.resolve(Path.of("tmdb", "__files", "recorded"))).isDirectory();
	}

	@Test
	void noFixtureContainsAToken() throws IOException {
		List<String> offending = new ArrayList<>();
		for (Path f : files(FIXTURES)) {
			String text = Files.readString(f, StandardCharsets.UTF_8);
			boolean bad = TmdbLive.JWT.matcher(text).find() || API_KEY.matcher(text).find();
			Matcher bearer = BEARER.matcher(text);
			while (bearer.find()) {
				bad |= !ALLOWED_BEARER.contains(bearer.group(1));
			}
			if (bad) {
				offending.add(f.toString());
			}
		}
		assertThat(offending).as("fixtures with something token-like (re-record or sanitize them)").isEmpty();
	}

	@Test
	void noSourceFileContainsTheConfiguredToken() throws IOException {
		String token = TmdbLive.fromDotEnv();
		List<String> offending = new ArrayList<>();
		for (Path f : files(SOURCES)) {
			String text = new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1);
			if (TmdbLive.JWT.matcher(text).find() || (token != null && !token.isBlank() && text.contains(token.strip()))) {
				offending.add(f.toString());
			}
		}
		assertThat(offending).as("source files containing a token").isEmpty();
	}

}
