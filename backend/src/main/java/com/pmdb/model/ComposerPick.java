package com.pmdb.model;

/**
 * The composer an entry write sets (step 15), resolved and validated before anything is written: a name to link
 * ignoring case or create, with TMDB's person id when it came from the TMDB title's composers. {@link #CLEAR} (no name)
 * removes the entry's composer.
 */
public record ComposerPick(String name, Integer tmdbPersonId) {

	/** Removes the entry's composer. */
	public static final ComposerPick CLEAR = new ComposerPick(null, null);

	public boolean clears() {
		return name == null;
	}

}
