package com.pmdb.repository.spec;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Composer;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Network;
import com.pmdb.model.entity.Person;
import com.pmdb.model.entity.SavedSearch;
import com.pmdb.model.entity.Studio;
import com.pmdb.model.entity.Tag;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.Objects;
import org.springframework.data.jpa.domain.PredicateSpecification;
import org.springframework.data.jpa.domain.Specification;

/**
 * The hidden filter, the one mechanism that keeps hidden data out of normal mode. Every repository query that returns
 * entries, tags, genres or counts composes one of these with the session's {@link SessionContext}.
 * <ul>
 * <li>Entries: normal mode sees only {@code hidden = false}; full mode sees everything. Rows reached through their
 * entry (watch events, watchthroughs, seasons) follow their entry ({@link #ownerVisibleTo}).</li>
 * <li>Tags and genres: normal mode sees a label only if it is not hidden itself <b>and</b> at least one visible,
 * non-deleted entry carries it. Otherwise a tag created in full mode for a hidden entry would show up in normal
 * mode.</li>
 * <li>Saved searches: normal mode sees only the ones created in normal mode ({@link #savedSearchVisibleTo}).</li>
 * <li>Actors and roles (step 13): normal mode sees an actor only if it is not hidden and a visible, live entry has a
 * role of it ({@link #personVisibleTo}); a role only if its entry is visible and its actor is not hidden
 * ({@link #castVisibleTo}).</li>
 * <li>Composers (step 15): no hidden flag of their own; normal mode sees a composer only if a visible, live entry names
 * it ({@link #composerVisibleTo}).</li>
 * <li>Directors and creators (step 20): no hidden flag either; normal mode sees a filmmaker only if a visible, live
 * entry names it as director or creator ({@link #filmmakerVisibleTo}).</li>
 * <li>Studios and networks (step 21): exactly like genres ({@link #studioVisibleTo}, {@link #networkVisibleTo},
 * {@link #studioHiddenFrom}, {@link #networkHiddenFrom}).</li>
 * </ul>
 * A missing context is a programming error (NullPointerException), never full access.
 */
public final class VisibilitySpecs {

	private VisibilitySpecs() {
	}

	/** Entries the session may see. A {@link PredicateSpecification}, so it composes into reads, counts and deletes. */
	public static PredicateSpecification<Entry> visibleTo(SessionContext ctx) {
		if (requireContext(ctx).fullAccess()) {
			return PredicateSpecification.unrestricted();
		}
		return (from, cb) -> ownerVisibleTo(ctx, from, cb);
	}

	/**
	 * For a row reached through its entry ({@code entry} is the path to it, e.g. {@code root.get("entry")} of a watch
	 * event, watchthrough or season): the row counts only if the session may see the entry. Normal mode: the entry is
	 * not hidden; full mode: always. The one normal-mode predicate for entries; {@link #visibleTo} uses it too
	 * (review R24).
	 */
	public static Predicate ownerVisibleTo(SessionContext ctx, Path<Entry> entry, CriteriaBuilder cb) {
		if (requireContext(ctx).fullAccess()) {
			return cb.conjunction();
		}
		return cb.isFalse(entry.get("hidden"));
	}

	/**
	 * Rows of an entity with an {@code entry} association (watch events, watchthroughs, seasons) whose entry the
	 * session may see: {@link #ownerVisibleTo} on {@code root.get("entry")}.
	 */
	public static <T> Specification<T> entryVisibleTo(SessionContext ctx) {
		requireContext(ctx);
		return (root, query, cb) -> ownerVisibleTo(ctx, root.get("entry"), cb);
	}

	/**
	 * Genres the session must not be shown although it may link them (TMDB genres whose genre is hidden, see
	 * {@code GenreRepository.tmdbGenreIdsHiddenFrom}): in normal mode the hidden ones, in full mode none.
	 */
	public static Specification<Genre> genreHiddenFrom(SessionContext ctx) {
		return labelHiddenFrom(ctx);
	}

	/**
	 * Studios the session must not be shown although it may link them (step 21: TMDB studios whose studio is hidden, see
	 * {@code StudioRepository.tmdbIdsHiddenFrom}): in normal mode the hidden ones, in full mode none. Like
	 * {@link #genreHiddenFrom}.
	 */
	public static Specification<Studio> studioHiddenFrom(SessionContext ctx) {
		return labelHiddenFrom(ctx);
	}

	/** Networks the session must not be shown although it may link them (step 21), like {@link #studioHiddenFrom}. */
	public static Specification<Network> networkHiddenFrom(SessionContext ctx) {
		return labelHiddenFrom(ctx);
	}

	private static <L> Specification<L> labelHiddenFrom(SessionContext ctx) {
		if (requireContext(ctx).fullAccess()) {
			return (root, query, cb) -> cb.disjunction();
		}
		return (root, query, cb) -> cb.isTrue(root.get("hidden"));
	}

	/** Tags the session may see. */
	public static Specification<Tag> tagVisibleTo(SessionContext ctx) {
		return labelVisibleTo(ctx, "tags");
	}

	/** Genres the session may see. */
	public static Specification<Genre> genreVisibleTo(SessionContext ctx) {
		return labelVisibleTo(ctx, "genres");
	}

	/** Studios the session may see (step 21): the genres' rule (not hidden, and carried by a visible live entry). */
	public static Specification<Studio> studioVisibleTo(SessionContext ctx) {
		return labelVisibleTo(ctx, "studios");
	}

	/** Networks the session may see (step 21): the genres' rule, like {@link #studioVisibleTo}. */
	public static Specification<Network> networkVisibleTo(SessionContext ctx) {
		return labelVisibleTo(ctx, "networks");
	}

	/**
	 * Saved searches the session may see. A saved search belongs to the mode it was created in, because it may use the
	 * full-access-only {@code hidden} field or name hidden labels: normal mode sees only the ones created in normal mode,
	 * full mode sees all of them.
	 */
	public static Specification<SavedSearch> savedSearchVisibleTo(SessionContext ctx) {
		if (requireContext(ctx).fullAccess()) {
			return Specification.unrestricted();
		}
		return (root, query, cb) -> cb.isFalse(root.get("fullAccess"));
	}

	/**
	 * For a label joined from an entry the session may already see (e.g. in a search's {@code EXISTS} subquery): the
	 * label counts only if the session may see it. Normal mode: not hidden itself (the entry is visible, so the label is
	 * used by a visible entry); full mode: always. A hidden tag or genre therefore matches nothing in normal mode,
	 * exactly like one that doesn't exist.
	 */
	public static Predicate linkedLabelVisibleTo(SessionContext ctx, From<?, ?> label, CriteriaBuilder cb) {
		if (requireContext(ctx).fullAccess()) {
			return cb.conjunction();
		}
		return cb.isFalse(label.get("hidden"));
	}

	/**
	 * Actors the session may see (step 13). Normal mode: the actor is not hidden itself <b>and</b> a role of it is on a
	 * live entry the session may see (an {@code EXISTS} subquery), so an actor that only hidden or trashed entries have
	 * a role of doesn't exist there, like a label only such entries carry. Full mode: every actor, also one without any
	 * role.
	 */
	public static Specification<Person> personVisibleTo(SessionContext ctx) {
		if (requireContext(ctx).fullAccess()) {
			return Specification.unrestricted();
		}
		return (root, query, cb) -> {
			Subquery<Integer> used = query.subquery(Integer.class);
			Root<CastRole> role = used.from(CastRole.class);
			Join<CastRole, Entry> entry = role.join("entry");
			used.select(cb.literal(1))
				.where(cb.equal(role.get("person").get("id"), root.get("id")), cb.isNull(entry.get("deletedAt")),
						ownerVisibleTo(ctx, entry, cb));
			return cb.and(cb.isFalse(root.get("hidden")), cb.exists(used));
		};
	}

	/**
	 * Actors the session must not be shown although TMDB lists them (the TMDB cast of the preview and the comparison
	 * screen, see {@code PersonRepository.tmdbPersonIdsHiddenFrom}): in normal mode the hidden ones, in full mode none.
	 */
	public static Specification<Person> personHiddenFrom(SessionContext ctx) {
		if (requireContext(ctx).fullAccess()) {
			return (root, query, cb) -> cb.disjunction();
		}
		return (root, query, cb) -> cb.isTrue(root.get("hidden"));
	}

	/**
	 * Roles the session may see: the role's entry is one the session may see ({@link #ownerVisibleTo}) and, in normal
	 * mode, its actor is not hidden. Callers add the entry or entries and their liveness ({@code CastSpecs}).
	 */
	public static Specification<CastRole> castVisibleTo(SessionContext ctx) {
		if (requireContext(ctx).fullAccess()) {
			return Specification.unrestricted();
		}
		return (root, query, cb) -> cb.and(ownerVisibleTo(ctx, root.get("entry"), cb),
				linkedPersonVisibleTo(ctx, root.join("person"), cb));
	}

	/**
	 * For an actor joined from a role of an entry the session may already see (the search's {@code actor} condition,
	 * {@link #castVisibleTo}): the actor counts only if the session may see it. Normal mode: not hidden; full mode:
	 * always. A hidden actor therefore matches nothing in normal mode, exactly like a name no actor has.
	 */
	public static Predicate linkedPersonVisibleTo(SessionContext ctx, From<?, ?> person, CriteriaBuilder cb) {
		if (requireContext(ctx).fullAccess()) {
			return cb.conjunction();
		}
		return cb.isFalse(person.get("hidden"));
	}

	/**
	 * Composers the session may see (step 15). Composers have no hidden flag, but in normal mode a composer exists only if
	 * a live entry the session may see names it (an {@code EXISTS} subquery), so one that only hidden or trashed entries
	 * name doesn't exist there, like a label only such entries carry. Full mode: every composer, also an unused one.
	 */
	public static Specification<Composer> composerVisibleTo(SessionContext ctx) {
		if (requireContext(ctx).fullAccess()) {
			return Specification.unrestricted();
		}
		return (root, query, cb) -> {
			Subquery<Integer> used = query.subquery(Integer.class);
			Root<Entry> entry = used.from(Entry.class);
			used.select(cb.literal(1))
				.where(cb.equal(entry.get("composer").get("id"), root.get("id")), cb.isNull(entry.get("deletedAt")),
						ownerVisibleTo(ctx, entry, cb));
			return cb.exists(used);
		};
	}

	/**
	 * Directors and creators the session may see (step 20, plan.md → Feature 11). Like {@link #composerVisibleTo}:
	 * filmmakers have no hidden flag, but in normal mode one exists only if a live entry the session may see names it as
	 * director or creator (an {@code EXISTS} subquery per list), so one that only hidden or trashed entries name doesn't
	 * exist there. Full mode: every filmmaker, also an unused one.
	 */
	public static Specification<Filmmaker> filmmakerVisibleTo(SessionContext ctx) {
		if (requireContext(ctx).fullAccess()) {
			return Specification.unrestricted();
		}
		return (root, query, cb) -> cb.or(namedIn(ctx, "directors", root, query, cb),
				namedIn(ctx, "creators", root, query, cb));
	}

	/** {@code EXISTS} a live entry the session may see whose list {@code list} names the filmmaker {@code root}. */
	private static Predicate namedIn(SessionContext ctx, String list, Root<Filmmaker> root,
			CriteriaQuery<?> query, CriteriaBuilder cb) {
		Subquery<Integer> used = query.subquery(Integer.class);
		Root<Entry> entry = used.from(Entry.class);
		Join<Entry, Filmmaker> named = entry.join(list);
		used.select(cb.literal(1))
			.where(cb.equal(named.get("id"), root.get("id")), cb.isNull(entry.get("deletedAt")),
					ownerVisibleTo(ctx, entry, cb));
		return cb.exists(used);
	}

	/**
	 * {@code association} is the attribute of {@link Entry} that holds the label ("tags", "genres", "studios" or
	 * "networks").
	 */
	private static <L> Specification<L> labelVisibleTo(SessionContext ctx, String association) {
		if (requireContext(ctx).fullAccess()) {
			return Specification.unrestricted();
		}
		return (root, query, cb) -> {
			Subquery<Integer> used = query.subquery(Integer.class);
			Root<Entry> entry = used.from(Entry.class);
			Join<Entry, L> label = entry.join(association);
			used.select(cb.literal(1))
				.where(cb.equal(label.get("id"), root.get("id")), cb.isNull(entry.get("deletedAt")),
						visibleTo(ctx).toPredicate(entry, cb));
			return cb.and(cb.isFalse(root.get("hidden")), cb.exists(used));
		};
	}

	private static SessionContext requireContext(SessionContext ctx) {
		return Objects.requireNonNull(ctx, "SessionContext is required");
	}

}
