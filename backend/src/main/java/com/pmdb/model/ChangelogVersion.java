package com.pmdb.model;

import java.util.List;

/**
 * One released version of the changelog: its heading ({@code ## [1.4.0] - 2026-12-06}; the date is empty when the
 * heading has none) and its sections ({@code ### Added}, ...) with their entries.
 */
public record ChangelogVersion(String version, String date, List<Section> sections) {

	/** A {@code ###} section of a version and its {@code - } entries, in the file's order. */
	public record Section(String title, List<String> items) {
	}

}
