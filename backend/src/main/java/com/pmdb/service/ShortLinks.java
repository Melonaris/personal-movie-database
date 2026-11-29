package com.pmdb.service;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The shorts rule (step 30, plan.md → Feature 22 "Links"): a YouTube video link in any form the trailer accepts
 * ({@link TrailerLinks}), or a bare YouTube key, becomes the bare 11-character key; an Instagram Reel or post link, or
 * the stored form itself, becomes {@code instagram:<code>}; anything else (Dailymotion included) is rejected. The
 * stored value is never a URL: the app builds the embed and source URLs itself. The frontend's
 * {@code utils/short-link.ts} follows the same rules step by step (plain patterns, no URL parser); the shared cases in
 * {@code ShortLinksTest} and {@code short-link.spec.ts} keep them in step.
 */
public final class ShortLinks {

	public static final int MAX_LENGTH = TrailerLinks.MAX_LENGTH;

	/** The one message for every violation (it only describes what the client sent). */
	public static final String MESSAGE = "Not a YouTube Short or Instagram Reel link";

	/** An Instagram post code: 5 to 64 characters of {@code A-Z a-z 0-9 _ -} (the V16 CHECK has the same pattern). */
	private static final String CODE = "[A-Za-z0-9_-]{5,64}";

	private static final String IG_PREFIX = "instagram:";

	/** The stored Instagram form: {@code instagram:<code>} (prefix lowercase, exactly). */
	private static final Pattern STORED_INSTAGRAM = Pattern.compile(IG_PREFIX + CODE);

	/** Optional http(s) scheme, the authority (exactly a host), path, query, fragment (as {@link TrailerLinks}). */
	private static final Pattern LINK = Pattern
		.compile("(?:(?i:https?)://)?([^/?#]*)([^?#]*)(?:\\?([^#]*))?(?:#.*)?");

	/**
	 * {@code /reel/<code>}, {@code /reels/<code>}, {@code /p/<code>} or {@code /tv/<code>}, optionally after one
	 * {@code /<user name>} segment, a trailing {@code /} allowed.
	 */
	private static final Pattern IG_PATH = Pattern
		.compile("(?:/([A-Za-z0-9._]{1,30}))?/(?:reel|reels|p|tv)/(" + CODE + ")/?");

	private static final Set<String> INSTAGRAM = Set.of("instagram.com", "www.instagram.com");

	private ShortLinks() {
	}

	/**
	 * The stored key of {@code raw} (trimmed of characters up to U+0020, as the trailer), or null when it is no accepted
	 * link or key.
	 */
	public static String key(String raw) {
		if (raw == null) {
			return null;
		}
		String s = raw.trim();
		if (s.isEmpty() || s.length() > MAX_LENGTH || s.chars().anyMatch(c -> c < 0x21 || c > 0x7e)) {
			return null;
		}
		if (STORED_INSTAGRAM.matcher(s).matches()) {
			return s;
		}
		Matcher link = LINK.matcher(s);
		if (link.matches() && INSTAGRAM.contains(link.group(1).toLowerCase(Locale.ROOT))) {
			return instagram(link.group(2));
		}
		String key = TrailerLinks.key(s);
		return TrailerLinks.isYouTubeKey(key) ? key : null;
	}

	/** Whether {@code s} is exactly a stored short key of either site (no trimming). */
	public static boolean isKey(String s) {
		return TrailerLinks.isYouTubeKey(s) || (s != null && STORED_INSTAGRAM.matcher(s).matches());
	}

	/** The Instagram key of a path on an Instagram host, or null ({@code /share/...} and {@code /reels/audio/} too). */
	private static String instagram(String path) {
		Matcher m = IG_PATH.matcher(path);
		if (!m.matches()) {
			return null;
		}
		String user = m.group(1);
		// share links only resolve through Instagram; "audio" is a page of a sound, not a Reel
		if ((user != null && user.equalsIgnoreCase("share")) || m.group(2).equals("audio")) {
			return null;
		}
		return IG_PREFIX + m.group(2);
	}

}
