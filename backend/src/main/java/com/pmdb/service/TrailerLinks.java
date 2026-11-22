package com.pmdb.service;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The trailer rule (step 16, plan.md → Feature 7 "The field"): a YouTube link in one of the usual forms, or a bare
 * video key, becomes the key; anything else is rejected. The frontend's {@code utils/trailer-link.ts} follows the same
 * rules step by step (plain patterns, no URL parser, so both sides read a link the same way); the shared cases in
 * {@code TrailerLinksTest} and {@code trailer-link.spec.ts} keep them in step.
 */
public final class TrailerLinks {

	public static final int MAX_LENGTH = 2000;

	/** The one message for every violation (it only describes what the client sent). */
	public static final String MESSAGE = "must be a YouTube video link";

	/** A YouTube video key: 11 characters of {@code A-Z a-z 0-9 _ -} (the V7 CHECK has the same pattern). */
	private static final String KEY = "[A-Za-z0-9_-]{11}";

	private static final Pattern BARE_KEY = Pattern.compile(KEY);

	/** Optional http(s) scheme, the authority (exactly a host, see {@link #YOUTUBE}), path, query, fragment. */
	private static final Pattern LINK = Pattern
		.compile("(?:(?i:https?)://)?([^/?#]*)([^?#]*)(?:\\?([^#]*))?(?:#.*)?");

	private static final Pattern WATCH_PATH = Pattern.compile("/watch/?");

	private static final Pattern VIDEO_PATH = Pattern.compile("/(?:embed|shorts|live)/(" + KEY + ")/?");

	private static final Pattern EMBED_PATH = Pattern.compile("/embed/(" + KEY + ")/?");

	private static final Pattern SHORT_PATH = Pattern.compile("/(" + KEY + ")/?");

	private static final Set<String> YOUTUBE = Set.of("youtube.com", "www.youtube.com", "m.youtube.com",
			"music.youtube.com");

	private static final Set<String> NOCOOKIE = Set.of("youtube-nocookie.com", "www.youtube-nocookie.com");

	private TrailerLinks() {
	}

	/**
	 * The key of {@code raw} (trimmed of characters up to U+0020, never other whitespace, so both sides agree), or null
	 * when it is no accepted link or key.
	 */
	public static String key(String raw) {
		if (raw == null) {
			return null;
		}
		// String.trim: characters up to U+0020 only, exactly like the frontend's trimLink
		String s = raw.trim();
		if (s.isEmpty() || s.length() > MAX_LENGTH || s.chars().anyMatch(c -> c < 0x21 || c > 0x7e)) {
			return null;
		}
		if (BARE_KEY.matcher(s).matches()) {
			return s;
		}
		Matcher link = LINK.matcher(s);
		if (!link.matches()) {
			return null;
		}
		String host = link.group(1).toLowerCase(Locale.ROOT);
		String path = link.group(2);
		if (host.equals("youtu.be")) {
			return group(SHORT_PATH, path);
		}
		if (NOCOOKIE.contains(host)) {
			return group(EMBED_PATH, path);
		}
		if (!YOUTUBE.contains(host)) {
			return null;
		}
		if (WATCH_PATH.matcher(path).matches()) {
			return watchKey(link.group(3));
		}
		return group(VIDEO_PATH, path);
	}

	/** Whether {@code s} is exactly a YouTube video key (TMDB's keys, step 16; no trimming). */
	public static boolean isKey(String s) {
		return s != null && BARE_KEY.matcher(s).matches();
	}

	/** The first {@code v} parameter of a watch link's query, if it is a key. */
	private static String watchKey(String query) {
		if (query == null) {
			return null;
		}
		for (String param : query.split("&")) {
			if (param.startsWith("v=")) {
				String v = param.substring(2);
				return BARE_KEY.matcher(v).matches() ? v : null;
			}
		}
		return null;
	}

	private static String group(Pattern pattern, String path) {
		Matcher m = pattern.matcher(path);
		return m.matches() ? m.group(1) : null;
	}

}
