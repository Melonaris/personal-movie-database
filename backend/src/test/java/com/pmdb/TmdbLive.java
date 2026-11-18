package com.pmdb;

import com.pmdb.model.properties.TmdbProperties;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Shared bits of the opt-in tests against the <b>real</b> TMDB ({@code TmdbLiveTest}, {@code TmdbFixtureRecorder}).
 * They only run when the environment variable {@value #FLAG} is {@code true}; only then is the token read, from the
 * environment variable {@code TMDB_API_KEY} or else from {@code backend/.env}. The normal {@code ./mvnw test} never
 * calls the real TMDB and never sends the token anywhere ({@code FixtureSecretsTest} only reads it from
 * {@code backend/.env} to make sure no source file contains it).
 * <p>
 * The token is never printed: not in assertion messages, not in logs.
 */
public final class TmdbLive {

	/** The environment variable that switches the live tests on. */
	public static final String FLAG = "TMDB_LIVE_TEST";

	/** The real TMDB v3 API. */
	public static final String BASE_URL = "https://api.themoviedb.org/3";

	/** A JWT-shaped string (a TMDB v4 read access token is one): must never appear in a fixture. */
	public static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}");

	private TmdbLive() {
	}

	/**
	 * The TMDB read access token: {@code TMDB_API_KEY} from the environment, else from {@code backend/.env}. Fails (as
	 * a test failure, without the value) when there is none.
	 */
	public static String token() {
		String key = System.getenv("TMDB_API_KEY");
		if (key == null || key.isBlank()) {
			key = fromDotEnv();
		}
		if (key == null || key.isBlank()) {
			throw new IllegalStateException(
					FLAG + " is set, but there is no TMDB_API_KEY (environment or backend/.env)");
		}
		return key.strip();
	}

	/** The token from {@code backend/.env}, or null; does not fail when there is no such file. */
	public static String fromDotEnv() {
		for (Path p : new Path[] { Path.of(".env"), Path.of("backend", ".env") }) {
			if (Files.isRegularFile(p)) {
				Properties props = new Properties();
				try (Reader r = Files.newBufferedReader(p)) {
					props.load(r);
				}
				catch (IOException e) {
					throw new IllegalStateException("Can't read " + p.toAbsolutePath());
				}
				return props.getProperty("TMDB_API_KEY");
			}
		}
		return null;
	}

	/** Properties for the real TMDB with the token. */
	public static TmdbProperties properties() {
		return new TmdbProperties(token(), BASE_URL, "en-US", Duration.ofSeconds(5), Duration.ofSeconds(15));
	}

}
