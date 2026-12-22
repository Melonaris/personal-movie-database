package com.pmdb.repository.spec;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.CollectionMember;
import com.pmdb.model.entity.Composer;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.model.entity.Person;
import com.pmdb.model.entity.SeriesCheck;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.EntryListFilter;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.model.field.FieldMetadata;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.jpa.domain.PredicateSpecification;
import org.springframework.data.jpa.domain.Specification;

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

	/**
	 * Entries whose TMDB id is one of {@code tmdbIds} (step 33: which of TMDB's recommendations are in the library, one
	 * query for all of them); an empty collection matches nothing, null = no restriction.
	 */
	public static PredicateSpecification<Entry> hasTmdbIdIn(Collection<Integer> tmdbIds) {
		if (tmdbIds == null) {
			return PredicateSpecification.unrestricted();
		}
		if (tmdbIds.isEmpty()) {
			return (from, cb) -> cb.disjunction();
		}
		return (from, cb) -> from.get("tmdbId").in(tmdbIds);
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

	/**
	 * Direct members of the collection {@code collectionId} (step 28, the collection page's entry list; EXISTS a
	 * {@code collection_entry} row, so no duplicate rows). No session needed: the membership belongs to the entry, which
	 * the caller filters, and the caller checked that the collection exists for the session.
	 */
	public static Specification<Entry> inCollection(UUID collectionId) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<CollectionMember> member = sq.from(CollectionMember.class);
			sq.select(cb.literal(1))
				.where(cb.equal(member.get("collectionId"), collectionId),
						cb.equal(member.get("entryId"), root.get("id")));
			return cb.exists(sq);
		};
	}

	/**
	 * Series the daily episode check looks up (step 35, plan.md → Feature 26): with a TMDB id, and not finished (airing
	 * status neither ENDED nor CANCELED; none counts as not finished) or without a check that found it complete, i.e. never
	 * checked yet or with episodes still to come. No session needed: the caller filters the entry.
	 */
	public static Specification<Entry> dueForEpisodeCheck() {
		return (root, query, cb) -> {
			Subquery<Integer> complete = query.subquery(Integer.class);
			Root<SeriesCheck> check = complete.from(SeriesCheck.class);
			complete.select(cb.literal(1))
				.where(cb.equal(check.get("entryId"), root.get("id")), cb.isTrue(check.get("complete")));
			List<SeriesStatus> finished = Arrays.stream(SeriesStatus.values()).filter(SeriesStatus::isFinished).toList();
			return cb.and(cb.equal(root.get("type"), EntryType.SERIES), cb.isNotNull(root.get("tmdbId")),
					cb.or(cb.isNull(root.get("seriesStatus")), cb.not(root.get("seriesStatus").in(finished)),
							cb.not(cb.exists(complete))));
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

	/**
	 * Entries with watch history (step 23, the ranking's eligibility, plan.md → Feature 14 "Decisions"): at least one
	 * watch event (movie) or at least one watchthrough of any status, IN_PROGRESS, FINISHED or ABANDONED (series). Two
	 * {@code EXISTS} subqueries, so no duplicate rows. The {@code status} field plays no part. The watch rows belong to
	 * the entry itself, so the caller's entry filter covers them.
	 */
	public static Specification<Entry> hasWatchHistory() {
		return (root, query, cb) -> {
			Subquery<Integer> events = query.subquery(Integer.class);
			Root<WatchEvent> e = events.from(WatchEvent.class);
			events.select(cb.literal(1)).where(cb.equal(e.get("entry"), root));
			Subquery<Integer> passes = query.subquery(Integer.class);
			Root<Watchthrough> w = passes.from(Watchthrough.class);
			passes.select(cb.literal(1)).where(cb.equal(w.get("entry"), root));
			return cb.or(cb.exists(events), cb.exists(passes));
		};
	}

	public static PredicateSpecification<Entry> hasStatus(EntryStatus status) {
		return (from, cb) -> cb.equal(from.get("status"), status);
	}

	/** Status null without an unknown marker: the entry has a "status needs input" task. */
	public static PredicateSpecification<Entry> statusIsMissing() {
		return isMissing("status", "status");
	}

	/** Entries of the types a field applies to (ALL = no restriction). */
	public static PredicateSpecification<Entry> appliesTo(AppliesTo appliesTo) {
		return switch (appliesTo) {
			case ALL -> PredicateSpecification.unrestricted();
			case MOVIE -> ofType(EntryType.MOVIE);
			case SERIES -> ofType(EntryType.SERIES);
		};
	}

	/** The column has a value (KNOWN). */
	public static PredicateSpecification<Entry> hasValue(String attribute) {
		return (from, cb) -> cb.isNotNull(from.get(attribute));
	}

	/** The column is null and the field is marked unknown (UNKNOWN). */
	public static PredicateSpecification<Entry> isUnknown(String fieldKey, String attribute) {
		return (from, cb) -> cb.and(cb.isNull(from.get(attribute)), cb.isMember(fieldKey, from.get("unknownFields")));
	}

	/** The column is null and the field is not marked unknown (MISSING). */
	public static PredicateSpecification<Entry> isMissing(String fieldKey, String attribute) {
		return (from, cb) -> cb.and(cb.isNull(from.get(attribute)),
				cb.isNotMember(fieldKey, from.get("unknownFields")));
	}

	/**
	 * An open task: the entry is MISSING at least one of {@code fields} that applies to its type (see
	 * {@link #fieldIsMissing}). No fields = nothing matches.
	 */
	public static Specification<Entry> hasOpenTask(SessionContext ctx, Collection<FieldMetadata> fields) {
		if (fields.isEmpty()) {
			return (root, query, cb) -> cb.disjunction();
		}
		return Specification.anyOf(fields.stream().map(f -> fieldIsMissing(ctx, f)).toList());
	}

	/**
	 * The field applies to the entry's type and is MISSING: a column that is null without an unknown marker (a
	 * {@code NOT EXISTS} on {@code entry_unknown_field}), or tags / genres without a label the session may see (the
	 * field-state rule for labels). Computed fields are never missing input.
	 */
	public static Specification<Entry> fieldIsMissing(SessionContext ctx, FieldMetadata field) {
		Specification<Entry> missing = switch (field.kind()) {
			case COLUMN -> Specification.where(isMissing(field.key(), field.path()));
			case JOIN -> Specification.not(hasLabel(ctx, field.association(), null));
			case REFERENCE -> Specification.not(hasComposer(null));
			case REFERENCE_LIST -> Specification.not(namesFilmmaker(field.association(), null));
			case COMPUTED, SEARCH -> throw new IllegalArgumentException("field " + field.key() + " has no tasks");
		};
		return Specification.where(appliesTo(field.appliesTo())).and(missing);
	}

	/**
	 * The entry names a composer (step 15) whose name is one of {@code names} ignoring case; {@code names} null = any
	 * composer. An {@code EXISTS} subquery, so NEQ (its negation) also matches entries without a composer. Composers have
	 * no hidden flag, and the entry itself is filtered by the caller, so nothing hidden is reached.
	 */
	public static Specification<Entry> hasComposer(Collection<String> names) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<Composer> c = sq.from(Composer.class);
			Predicate same = cb.equal(c.get("id"), root.get("composer").get("id"));
			sq.select(cb.literal(1))
				.where(names == null ? same
						: cb.and(same, cb.lower(c.get("name"))
							.in(names.stream().map(n -> n.toLowerCase(Locale.ROOT)).toList())));
			return cb.exists(sq);
		};
	}

	/**
	 * The entry's list {@code association} ("directors" or "creators") names a filmmaker whose name is one of {@code names},
	 * ignoring case (lowered by the database on both sides, like the unique index); {@code names} null = anyone. A
	 * correlated {@code EXISTS}, so there are no duplicate rows. Filmmakers have no hidden flag, and the entry itself is
	 * filtered by the caller, so nothing hidden is reached.
	 */
	public static Specification<Entry> namesFilmmaker(String association, Collection<String> names) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<Entry> entry = sq.correlate(root);
			Join<Entry, Filmmaker> f = entry.join(association);
			Predicate match = names == null ? cb.conjunction()
					: cb.or(names.stream()
						.map(n -> cb.equal(cb.lower(f.get("name")), cb.lower(cb.literal(n))))
						.toArray(Predicate[]::new));
			sq.select(cb.literal(1)).where(match);
			return cb.exists(sq);
		};
	}

	/**
	 * The entry carries at least one label of {@code association} ("tags" or "genres") that the session may see and
	 * whose name is one of {@code names} (ignoring case); {@code names} null = any visible label. An {@code EXISTS}
	 * subquery, so there are no duplicate rows. In normal mode hidden labels never match
	 * ({@link VisibilitySpecs#linkedLabelVisibleTo}).
	 */
	public static Specification<Entry> hasLabel(SessionContext ctx, String association, Collection<String> names) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<Entry> entry = sq.correlate(root);
			Join<Entry, ?> label = entry.join(association);
			Predicate visible = VisibilitySpecs.linkedLabelVisibleTo(ctx, label, cb);
			Predicate named = names == null ? cb.conjunction()
					: cb.lower(label.get("name")).in(names.stream().map(n -> n.toLowerCase(Locale.ROOT)).toList());
			sq.select(cb.literal(1)).where(visible, named);
			return cb.exists(sq);
		};
	}

	/**
	 * The entry has a role of an actor the session may see whose name is one of {@code names} (ignoring case);
	 * {@code names} null = any such actor (step 13, decision D2). An {@code EXISTS} subquery. In normal mode a hidden
	 * actor never matches ({@link VisibilitySpecs#linkedPersonVisibleTo}); the entry itself is already visible.
	 */
	public static Specification<Entry> hasActor(SessionContext ctx, Collection<String> names) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<CastRole> role = sq.from(CastRole.class);
			Join<CastRole, Person> person = role.join("person");
			Predicate visible = VisibilitySpecs.linkedPersonVisibleTo(ctx, person, cb);
			Predicate named = names == null ? cb.conjunction()
					: cb.lower(person.get("name")).in(names.stream().map(n -> n.toLowerCase(Locale.ROOT)).toList());
			sq.select(cb.literal(1)).where(cb.equal(role.get("entry").get("id"), root.get("id")), visible, named);
			return cb.exists(sq);
		};
	}

}
