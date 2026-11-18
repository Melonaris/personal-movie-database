package com.pmdb.repository.spec;

import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntryListFilter;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.WatchthroughStatus;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.domain.PredicateSpecification;

/**
 * Building blocks for entry queries. They compose with each other and with {@link VisibilitySpecs}; the repository's
 * {@code SessionContext} methods always add the visibility and trash conditions on top. A null argument means "no
 * restriction".
 */
public final class EntrySpecs {

	private EntrySpecs() {
	}

	/** Not in the trash. */
	public static PredicateSpecification<Entry> notDeleted() {
		return (from, cb) -> cb.isNull(from.get("deletedAt"));
	}

	/** In the trash (soft deleted). */
	public static PredicateSpecification<Entry> inTrash() {
		return (from, cb) -> cb.isNotNull(from.get("deletedAt"));
	}

	public static PredicateSpecification<Entry> hasId(UUID id) {
		return (from, cb) -> cb.equal(from.get("id"), id);
	}

	/** Entries with this TMDB id; null = no restriction. */
	public static PredicateSpecification<Entry> hasTmdbId(Integer tmdbId) {
		return tmdbId == null ? PredicateSpecification.unrestricted()
				: (from, cb) -> cb.equal(from.get("tmdbId"), tmdbId);
	}

	/** Only movies or only series; null = both. */
	public static PredicateSpecification<Entry> ofType(EntryType type) {
		return type == null ? PredicateSpecification.unrestricted() : (from, cb) -> cb.equal(from.get("type"), type);
	}

	/**
	 * Only hidden (true) or only visible (false) entries; null = both. Full mode only: the service never passes it for
	 * a normal session, and in normal mode {@link VisibilitySpecs#visibleTo} already excludes hidden entries.
	 */
	public static PredicateSpecification<Entry> hiddenIs(Boolean hidden) {
		return hidden == null ? PredicateSpecification.unrestricted()
				: (from, cb) -> cb.equal(from.get("hidden"), hidden);
	}

	/** The quick filters of the list; null or ALL = no restriction. */
	public static Specification<Entry> quickFilter(EntryListFilter filter) {
		if (filter == null) {
			return Specification.unrestricted();
		}
		return switch (filter) {
			case ALL -> Specification.unrestricted();
			case WATCHLIST -> Specification.where(hasStatus(EntryStatus.WANT_TO_WATCH));
			case WATCHED -> Specification.where(hasStatus(EntryStatus.WATCHED));
			case STATUS_NEEDS_INPUT -> Specification.where(statusIsMissing());
			case WATCHING -> currentlyWatching();
		};
	}

	/** Entries with an IN_PROGRESS watchthrough ("Currently watching"; EXISTS, so no duplicate rows). */
	public static Specification<Entry> currentlyWatching() {
		return (root, query, cb) -> {
			Subquery<Integer> running = query.subquery(Integer.class);
			Root<Watchthrough> w = running.from(Watchthrough.class);
			running.select(cb.literal(1))
				.where(cb.equal(w.get("entry"), root), cb.equal(w.get("status"), WatchthroughStatus.IN_PROGRESS));
			return cb.exists(running);
		};
	}

	public static PredicateSpecification<Entry> hasStatus(EntryStatus status) {
		return (from, cb) -> cb.equal(from.get("status"), status);
	}

	/** Status null without an unknown marker: the entry has a "status needs input" task. */
	public static PredicateSpecification<Entry> statusIsMissing() {
		return (from, cb) -> cb.and(cb.isNull(from.get("status")),
				cb.isNotMember("status", from.get("unknownFields")));
	}

}
