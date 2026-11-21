package com.pmdb.service;

import java.util.Locale;
import java.util.UUID;

/**
 * When two character texts name the same character (review R60, plan.md → Feature 5): ignoring case and extra spaces
 * (leading, trailing and runs of whitespace inside). No character (null or blank) is a character of its own, equal
 * only to no character. The one rule for the comparison screen's attached roles, the duplicate skip of
 * {@code addCast} and the import's repeated roles.
 */
public final class CharacterNames {

	private CharacterNames() {
	}

	/** The comparison form of a character text: stripped, whitespace runs as one space, lower case; "" for none. */
	public static String key(String character) {
		return character == null ? "" : character.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	/** Whether the two texts name the same character. */
	public static boolean same(String a, String b) {
		return key(a).equals(key(b));
	}

	/** A role's identity on one entry: its actor (by id) and its character ({@link #key}). */
	public static String pair(UUID personId, String character) {
		return personId + "\n" + key(character);
	}

	/** A TMDB role's identity: TMDB's actor (by TMDB person id) and its character ({@link #key}). */
	public static String tmdbPair(int tmdbPersonId, String character) {
		return tmdbPersonId + "\n" + key(character);
	}

}
