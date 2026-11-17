package com.pmdb.tags;

import static com.pmdb.entry.EntryRepository.visibleOnly;

import com.pmdb.auth.SessionContext;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tag and genre queries; part of the SessionContext repository layer (see {@code EntryRepository}). These queries
 * don't select {@code Entry}, so the entity filter doesn't cover them: in normal mode they filter explicitly on the
 * label's own {@code hidden} flag <b>and</b> only return labels used by at least one visible, non-deleted entry.
 * Otherwise a tag created in full mode for a hidden entry would show up in normal mode.
 */
@Repository
@Transactional(readOnly = true)
public class LabelRepository {

	@PersistenceContext
	private EntityManager em;

	/** Tags whose name contains {@code q} (case-insensitive), sorted by name. */
	public List<Tag> tags(SessionContext ctx, String q, int limit) {
		return labels(ctx, Tag.class, "tags", q, limit);
	}

	/** Genres whose name contains {@code q} (case-insensitive), sorted by name. */
	public List<Genre> genres(SessionContext ctx, String q, int limit) {
		return labels(ctx, Genre.class, "genres", q, limit);
	}

	/** A tag the session may see (same rule as the list). */
	public Optional<Tag> tag(SessionContext ctx, UUID id) {
		return label(ctx, Tag.class, "tags", id);
	}

	public Optional<Genre> genre(SessionContext ctx, UUID id) {
		return label(ctx, Genre.class, "genres", id);
	}

	/** The visible tag with exactly this name, for linking in either mode. */
	public Optional<Tag> visibleTagNamed(String name) {
		return em.createQuery("select t from Tag t where t.name = :name and t.hidden = false", Tag.class)
			.setParameter("name", name)
			.getResultStream()
			.findFirst();
	}

	/** Full mode only: the hidden tag with exactly this name. */
	public Optional<Tag> hiddenTagNamed(SessionContext ctx, String name) {
		requireFull(ctx);
		return em.createQuery("select t from Tag t where t.name = :name and t.hidden = true", Tag.class)
			.setParameter("name", name)
			.getResultStream()
			.findFirst();
	}

	/** A visible genre with exactly this name (TMDB genres first). */
	public Optional<Genre> visibleGenreNamed(String name) {
		return genreNamed(name, false);
	}

	/** Full mode only: a hidden genre with exactly this name. */
	public Optional<Genre> hiddenGenreNamed(SessionContext ctx, String name) {
		requireFull(ctx);
		return genreNamed(name, true);
	}

	private Optional<Genre> genreNamed(String name, boolean hidden) {
		return em
			.createQuery("select g from Genre g where g.name = :name and g.hidden = :hidden"
					+ " order by g.tmdbGenreId nulls last, g.id", Genre.class)
			.setParameter("name", name)
			.setParameter("hidden", hidden)
			.setMaxResults(1)
			.getResultStream()
			.findFirst();
	}

	private <T> List<T> labels(SessionContext ctx, Class<T> type, String collection, String q, int limit) {
		String jpql = "select l from " + type.getSimpleName() + " l where lower(l.name) like :q escape '!'"
				+ usedVisibly(ctx, collection) + " order by lower(l.name), l.id";
		return em.createQuery(jpql, type)
			.setParameter("q", "%" + escapeLike(q == null ? "" : q.strip().toLowerCase(Locale.ROOT)) + "%")
			.setMaxResults(Math.clamp(limit, 1, 500))
			.getResultList();
	}

	private <T> Optional<T> label(SessionContext ctx, Class<T> type, String collection, UUID id) {
		String jpql = "select l from " + type.getSimpleName() + " l where l.id = :id" + usedVisibly(ctx, collection);
		return em.createQuery(jpql, type).setParameter("id", id).getResultStream().findFirst();
	}

	/**
	 * Normal mode: the label is not hidden itself and at least one visible, non-deleted entry carries it. Full mode:
	 * every label.
	 */
	private static String usedVisibly(SessionContext ctx, String collection) {
		if (Objects.requireNonNull(ctx, "SessionContext is required").fullAccess()) {
			return "";
		}
		return " and l.hidden = false and exists (select 1 from Entry e join e." + collection
				+ " x where x = l and e.deletedAt is null" + visibleOnly(ctx, "e") + ")";
	}

	private static String escapeLike(String s) {
		return s.replace("!", "!!").replace("%", "!%").replace("_", "!_");
	}

	private static void requireFull(SessionContext ctx) {
		if (!Objects.requireNonNull(ctx, "SessionContext is required").fullAccess()) {
			throw new IllegalStateException("full access only");
		}
	}

}
