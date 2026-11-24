package com.pmdb.model.entity;

/**
 * What studios and networks (step 21, plan.md → Feature 12) have in common: a {@link Label} with an optional TMDB id
 * (TMDB's company id for a studio, its network id for a network: separate id spaces, so two tables). Linked like genres:
 * a TMDB studio or network by its TMDB id first, else by name ignoring case.
 */
public interface CompanyLabel extends Label {

	/** The longest name the database takes ({@code studio_name_check} / {@code network_name_check}). */
	int MAX_NAME = 300;

	/** The field keys of the two kinds. */
	java.util.Set<String> KEYS = java.util.Set.of("studio", "network");

	/** TMDB's id of the company or network, or null for one typed by hand. */
	Integer getTmdbId();

	/** Fills the TMDB id of one that was created without one (see LabelService: backfill by name). */
	void setTmdbId(Integer tmdbId);

	void setHidden(boolean hidden);

}
