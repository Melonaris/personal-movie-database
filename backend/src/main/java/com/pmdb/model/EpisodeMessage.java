package com.pmdb.model;

import java.util.UUID;

/**
 * A message to the notification service that episodes of a series are out (step 35), exactly the JSON it takes: it
 * refuses a field it doesn't know. {@code data} names the newest episode.
 */
public record EpisodeMessage(String sender, String key, String type, String visibility, String state, String title,
		Data data) {

	/** The service's limit for a title. */
	public static final int MAX_TITLE = 200;

	public record Data(int season, int episode) {
	}

	/** The first or the last episode of what came out. */
	public record Episode(int season, int number) {
	}

	/**
	 * The message of one series, each with its own key {@code series-<entry id>}; a hidden one is {@code private}, which
	 * only the full login sees there.
	 */
	public static EpisodeMessage of(UUID entryId, String seriesTitle, boolean hidden, Episode first, Episode last) {
		return new EpisodeMessage("pmdb", "series-" + entryId, "progress", hidden ? "private" : "public", "released",
				title(seriesTitle, first, last), new Data(last.season(), last.number()));
	}

	/**
	 * "Yellowjackets: S4 E5 is out", "Emily in Paris: S6 E1–E10 are out", across seasons "X: S1 E10 – S2 E3 are out". A
	 * series title that makes it too long is cut, never the episodes.
	 */
	static String title(String seriesTitle, Episode first, Episode last) {
		String start = "S" + first.season() + " E" + first.number();
		String news;
		if (first.equals(last)) {
			news = ": " + start + " is out";
		}
		else if (first.season() == last.season()) {
			news = ": " + start + "–E" + last.number() + " are out";
		}
		else {
			news = ": " + start + " – S" + last.season() + " E" + last.number() + " are out";
		}
		int room = MAX_TITLE - news.length();
		if (seriesTitle.length() <= room) {
			return seriesTitle + news;
		}
		int end = room - 1;
		if (Character.isHighSurrogate(seriesTitle.charAt(end - 1))) {
			end--;
		}
		return seriesTitle.substring(0, end).stripTrailing() + "…" + news;
	}

}
