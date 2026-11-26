package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The rule for an actor's picture URL (plan.md → Feature 5 "Pictures by URL", step 13): {@code http} or {@code https}
 * (ignoring case), absolute with a host, no user info ({@code user:password@}), no whitespace or control characters,
 * at most {@value #MAX_LENGTH} characters. Surrounding whitespace is trimmed first (a pasted URL). The backend never
 * fetches the URL. The frontend has the same rule ({@code utils/picture-url.ts}), the database's CHECK is the backstop.
 */
public final class PictureUrls {

	public static final int MAX_LENGTH = 2000;

	/** The one message for every violation (it only describes what the client sent). */
	public static final String MESSAGE = "must be an http or https URL of at most 2000 characters";

	private PictureUrls() {
	}

	/** The URL, trimmed, or a 400 under {@code key} (e.g. {@code pictureUrl}, {@code people[2].pictureUrl}). */
	public static String check(String raw, String key) {
		if (!valid(raw)) {
			throw new FieldValidationException(key, MESSAGE);
		}
		return raw.strip();
	}

	/** Whether {@code raw} (trimmed) follows the rule. */
	public static boolean valid(String raw) {
		if (raw == null) {
			return false;
		}
		String url = raw.strip();
		if (url.isEmpty() || url.length() > MAX_LENGTH || url.codePoints().anyMatch(PictureUrls::forbidden)) {
			return false;
		}
		URI uri;
		try {
			uri = new URI(url);
		}
		catch (URISyntaxException e) {
			return false;
		}
		String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
		String authority = uri.getRawAuthority();
		return (scheme.equals("http") || scheme.equals("https")) && uri.isAbsolute() && !uri.isOpaque()
				&& authority != null && !authority.isEmpty() && !authority.contains("@") && uri.getRawUserInfo() == null;
	}

	/** A TMDB profile photo path the {@code person} CHECK accepts: {@code /} then 1 to 199 non-space characters (D3). */
	private static final Pattern TMDB_PROFILE_PATH = Pattern.compile("/\\S{1,199}");

	/** Whether {@code path} is a TMDB profile photo path the app stores (decision D3). */
	public static boolean isTmdbProfilePath(String path) {
		return path != null && TMDB_PROFILE_PATH.matcher(path).matches();
	}

	/** TMDB's image CDN with the profile size the app shows (the frontend's {@code tmdbProfileUrl} builds the same URL). */
	private static final String TMDB_PROFILE_BASE = "https://image.tmdb.org/t/p/w185";

	/** The picture URL a new actor gets from TMDB's profile path (decision D3), or null for no (or a malformed) path. */
	public static String tmdbProfileUrl(String path) {
		return isTmdbProfilePath(path) ? TMDB_PROFILE_BASE + path : null;
	}

	private static boolean forbidden(int c) {
		return Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c);
	}

}
