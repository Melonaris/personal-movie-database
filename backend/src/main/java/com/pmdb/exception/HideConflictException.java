package com.pmdb.exception;

import java.util.List;
import java.util.UUID;

/**
 * A full session asked to hide an entry that is directly in collections that are not hidden (step 28, plan.md →
 * Feature 20, "Hiding an entry that is in collections"): hidden content only goes into hidden collections, so the
 * plain hide is refused (409) with those collections, and the client may send the hide again with
 * {@code forceHidden=true}, which takes the entry out of them first. Only ever thrown for a full session (normal mode
 * can't hide), so it tells nothing to normal mode.
 */
public class HideConflictException extends RuntimeException {

	/** The message under the key {@code hidden}. */
	public static final String MESSAGE = "is in collections that are not hidden";

	private final transient List<Holder> collections;

	public HideConflictException(List<Holder> collections) {
		super("hidden: " + MESSAGE);
		this.collections = List.copyOf(collections);
	}

	/** The collections that are not hidden and directly hold the entry, by name ignoring case, then id. */
	public List<Holder> collections() {
		return collections;
	}

	/** One collection that holds the entry. */
	public record Holder(UUID id, String name) {
	}

}
