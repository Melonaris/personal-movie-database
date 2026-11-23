package com.pmdb;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Entries that a build profile adds to the lists of the shared tests (docs/architecture.md → "Demo build", "Leak test
 * supplement"). A profile with sources of its own puts these resources on the test classpath; the shared tests merge
 * them, so they cover the profile's classes and endpoints without naming any of them. Without the profile the resources
 * don't exist and nothing is added.
 * <p>
 * Format: UTF-8 text, one entry per line; blank lines and lines starting with {@code #} are skipped. A list has one
 * value per line, a map {@code key = value} (split at the first {@code =}).
 */
public final class TestSupplement {

	/** Write endpoints and their covering normal-mode tests, merged into {@code HiddenModeLeakTest.WRITE_ENDPOINT_TESTS}. */
	public static final String WRITE_ENDPOINT_TESTS = "test-supplement/write-endpoint-tests.txt";

	/** Repository class names merged into {@code ArchitectureTest.GUARDED_REPOSITORIES}. */
	public static final String GUARDED_REPOSITORIES = "test-supplement/guarded-repositories.txt";

	/** Repository class names merged into {@code ArchitectureTest.UNGUARDED_REPOSITORIES}. */
	public static final String UNGUARDED_REPOSITORIES = "test-supplement/unguarded-repositories.txt";

	/**
	 * Main classes the profile adds; {@code ArchitectureTest} fails in the profile's run if any of them was not imported
	 * (so the profile's coverage can't silently vanish).
	 */
	public static final String PROFILE_CLASSES = "test-supplement/profile-classes.txt";

	/**
	 * The login passwords of the profile's run (map: {@code normal = ...}, {@code full = ...}), used by
	 * {@code AuthTestSupport} instead of the shared test passwords.
	 */
	public static final String PASSWORDS = "test-supplement/passwords.txt";

	/**
	 * Spring properties the profile's run loads over {@code src/test/resources/application.properties} (the hashes
	 * behind {@link #PASSWORDS}). Not read by this class: the profile points {@code spring.config.additional-location}
	 * at it (pom.xml).
	 */
	public static final String AUTH_PROPERTIES = "test-supplement/auth.properties";

	/** Every supplement resource (none of them may exist without the profile). */
	public static final List<String> ALL = List.of(WRITE_ENDPOINT_TESTS, GUARDED_REPOSITORIES, UNGUARDED_REPOSITORIES,
			PROFILE_CLASSES, PASSWORDS, AUTH_PROPERTIES);

	private TestSupplement() {
	}

	/** Whether the resource is on the test classpath at all. */
	public static boolean present(String resource) {
		return !urls(resource).isEmpty();
	}

	/** The values of a list resource (all copies on the classpath); empty if there is none. */
	public static List<String> lines(String resource) {
		List<String> values = new ArrayList<>();
		for (URL url : urls(resource)) {
			try (InputStream in = url.openStream()) {
				new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
					.map(String::strip)
					.filter(line -> !line.isEmpty() && !line.startsWith("#"))
					.forEach(values::add);
			}
			catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
		return values;
	}

	/**
	 * {@code base} plus the entries of a map resource. A key that is already in {@code base} (or twice in the
	 * resource) fails: a supplement only adds.
	 */
	public static Map<String, String> merged(Map<String, String> base, String resource) {
		Map<String, String> result = new LinkedHashMap<>(base);
		for (String line : lines(resource)) {
			int at = line.indexOf('=');
			if (at <= 0) {
				throw new IllegalStateException(resource + ": not a 'key = value' line: " + line);
			}
			String key = line.substring(0, at).strip();
			if (result.putIfAbsent(key, line.substring(at + 1).strip()) != null) {
				throw new IllegalStateException(resource + ": " + key + " is listed already");
			}
		}
		return Collections.unmodifiableMap(result);
	}

	private static List<URL> urls(String resource) {
		try {
			return Collections.list(TestSupplement.class.getClassLoader().getResources(resource));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
