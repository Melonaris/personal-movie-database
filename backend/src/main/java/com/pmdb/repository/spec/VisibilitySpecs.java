package com.pmdb.repository.spec;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.SavedSearch;
import com.pmdb.model.entity.Tag;
import jakarta.persistence.criteria.CriteriaBuilder;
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

	/** {@code collection} is the attribute of {@link Entry} that holds the label ("tags" or "genres"). */
	private static <L> Specification<L> labelVisibleTo(SessionContext ctx, String collection) {
		if (requireContext(ctx).fullAccess()) {
			return Specification.unrestricted();
		}
		return (root, query, cb) -> {
			Subquery<Integer> used = query.subquery(Integer.class);
			Root<Entry> entry = used.from(Entry.class);
			Join<Entry, L> label = entry.join(collection);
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
