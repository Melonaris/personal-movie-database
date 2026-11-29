package com.pmdb.service;

import java.util.regex.Pattern;

/**
 * The shorts rule (step 30, plan.md → Feature 22 "Links"): a YouTube video link in any form the trailer accepts
 * ({@link TrailerLinks}), or a bare YouTube key, becomes the bare 11-character key; anything else (Dailymotion and,
 * since step 30.10, Instagram included) is rejected. The stored value is never a URL: the app builds the embed and
 * source URLs itself. The frontend's {@code utils/short-link.ts} follows the same rules; the shared cases in
 * {@code ShortLinksTest} and {@code short-link.spec.ts} keep them in step.
 */
public final class ShortLinks {

	public static final int MAX_LENGTH = TrailerLinks.MAX_LENGTH;

	/** The one message for every violation (it only describes what the client sent). */
	public static final String MESSAGE = "Not a YouTube Short link";

	/**
	 * The stored form of an Instagram Reel from before step 30.10 ({@code instagram:<code>}, the V16 CHECK's second
	 * form). V17 deleted such rows; an export file of version 10 written before may still have them, and the import
	 * leaves them out ({@link #isRemovedInstagramKey}).
	 */
	private static final Pattern REMOVED_INSTAGRAM = Pattern.compile("instagram:[A-Za-z0-9_-]{5,64}");

	private ShortLinks() {
	}

	/**
	 * The stored key of {@code raw} (trimmed of characters up to U+0020, as the trailer), or null when it is no accepted
	 * link or key.
	 */
	public static String key(String raw) {
		String key = TrailerLinks.key(raw);
		return TrailerLinks.isYouTubeKey(key) ? key : null;
	}

	/**
	 * Whether {@code raw} (trimmed like {@link #key}) is the stored form of an Instagram Reel, which the app no longer
	 * has (step 30.10): the import leaves such a short out instead of refusing the file.
	 */
	public static boolean isRemovedInstagramKey(String raw) {
		return raw != null && REMOVED_INSTAGRAM.matcher(raw.trim()).matches();
	}

}
