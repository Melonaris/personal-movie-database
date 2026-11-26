package com.pmdb.repository;

import static com.pmdb.repository.spec.EntrySpecs.hasId;
import static com.pmdb.repository.spec.EntrySpecs.inTrash;
import static com.pmdb.repository.spec.EntrySpecs.notDeleted;
import static com.pmdb.repository.spec.VisibilitySpecs.visibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.repository.spec.EntrySpecs;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.DeleteSpecification;
import org.springframework.data.jpa.domain.PredicateSpecification;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.domain.UpdateSpecification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/**
 * Entries. <b>Read and delete only through the methods that take a {@link SessionContext}</b>: they always add
 * {@code VisibilitySpecs.visibleTo(ctx)} and the trash condition, so hidden entries stay hidden in normal mode and
 * deleted ones stay in the trash. (The inherited {@code findById} / {@code findAll} have no hidden filter; the
 * ArchitectureTest forbids calling them outside this package.)
 */
public interface EntryRepository extends JpaRepository<Entry, UUID>, JpaSpecificationExecutor<Entry> {

	/** A live (not deleted) entry the session may see. A hidden entry in normal mode is reported like a missing one. */
	default Optional<Entry> findLive(SessionContext ctx, UUID id) {
		return findOne(Specification.where(visibleTo(ctx)).and(notDeleted()).and(hasId(id)));
	}

	/**
	 * One page of live entries the session may see that match {@code filter}. The page's total counts the same
	 * entries, so hidden ones are never counted in normal mode.
	 */
	default Page<Entry> findLive(SessionContext ctx, Specification<Entry> filter, Pageable pageable) {
		return findAll(Specification.where(visibleTo(ctx)).and(notDeleted()).and(filter), pageable);
	}

	/** How many live entries the session may see match {@code filter} (hidden ones never count in normal mode). */
	default long countLive(SessionContext ctx, Specification<Entry> filter) {
		return count(Specification.where(visibleTo(ctx)).and(notDeleted()).and(filter));
	}

	/** All live entries the session may see that match {@code filter}, in {@code sort} order. */
	default List<Entry> findAllLive(SessionContext ctx, Specification<Entry> filter, Sort sort) {
		return findAll(Specification.where(visibleTo(ctx)).and(notDeleted()).and(filter), sort);
	}

	/**
	 * The ranking's pool (step 23, plan.md → Feature 14): the entries eligible for ranking that the session may see,
	 * i.e. live, visible ({@code VisibilitySpecs.visibleTo}, so normal mode never gets a hidden one) and with watch
	 * history ({@link EntrySpecs#hasWatchHistory}), ranked or not, by id (a stable order for
	 * the picking). Each carries its {@code rank_*} values.
	 */
	default List<Entry> findEligibleForRanking(SessionContext ctx) {
		return findAllLive(ctx, EntrySpecs.hasWatchHistory(), Sort.by("id"));
	}

	/** How many entries {@link #findEligibleForRanking} would return (hidden ones never count in normal mode). */
	default long countEligibleForRanking(SessionContext ctx) {
		return countLive(ctx, EntrySpecs.hasWatchHistory());
	}

	/**
	 * Writes one entry's new ranking values (step 23.4) with one {@code UPDATE} of the three {@code rank_*} columns
	 * only, on a live entry the session may see. A bulk update, not dirty checking: ranking is not an edit, so
	 * {@code Entry}'s {@code @PreUpdate} doesn't run and {@code updated_at} stays (plan.md → Feature 14 "Endpoints and
	 * hidden mode"). An entity of this entry already loaded in the persistence context keeps its old values. Returns
	 * whether a row was updated.
	 */
	default boolean updateRanking(SessionContext ctx, UUID id, double rating, double rd, int rounds) {
		UpdateSpecification<Entry> update = UpdateSpecification.<Entry>update((root, query, cb) -> {
			query.set(root.<Double>get("rankRating"), rating);
			query.set(root.<Double>get("rankRd"), rd);
			query.set(root.<Integer>get("rankRounds"), rounds);
		}).where(PredicateSpecification.where(visibleTo(ctx)).and(notDeleted()).and(hasId(id)));
		return update(update) > 0;
	}

	/** One row of the title duplicate check. */
	interface SimilarTitle {

		UUID getId();

		String getType();

		String getTitle();

		String getOriginalTitle();

		LocalDate getReleaseDate();

		String getPosterPath();

		String getStatus();

		boolean getHidden();

		double getScore();

	}

	/**
	 * The duplicate check by title: live entries the session may see whose title or original title is similar to
	 * {@code title} ({@code pg_trgm}: the {@code %} operator, i.e. similarity above {@code pg_trgm.similarity_threshold},
	 * 0.3 by default, using the trigram indexes), best match first. {@code type} null = both types. In normal mode
	 * hidden entries are never considered.
	 */
	default List<SimilarTitle> findSimilarTitles(SessionContext ctx, String title, String type, int limit) {
		return similarTitles(title, type, ctx.fullAccess(), Math.clamp(limit, 1, 50));
	}

	/** Use {@link #findSimilarTitles}: this one only filters hidden entries through {@code fullAccess}. */
	@Query(nativeQuery = true, value = """
			select e.id as id, e.type as type, e.title as title, e.original_title as originalTitle,
			       e.release_date as releaseDate, e.poster_path as posterPath, e.status as status,
			       e.hidden as hidden,
			       greatest(similarity(e.title, :title), coalesce(similarity(e.original_title, :title), 0)) as score
			from entry e
			where e.deleted_at is null
			  and (:fullAccess or e.hidden = false)
			  and (cast(:type as varchar) is null or e.type = cast(:type as varchar))
			  and (e.title % :title or e.original_title % :title)
			order by score desc, lower(e.title), e.id
			limit :limit
			""")
	List<SimilarTitle> similarTitles(String title, String type, boolean fullAccess, int limit);

	/** An entry in the trash the session may see. */
	default Optional<Entry> findInTrash(SessionContext ctx, UUID id) {
		return findOne(Specification.where(visibleTo(ctx)).and(inTrash()).and(hasId(id)));
	}

	/** One page of the trash the session may see. */
	default Page<Entry> findTrash(SessionContext ctx, Pageable pageable) {
		return findAll(Specification.where(visibleTo(ctx)).and(inTrash()), pageable);
	}

	/**
	 * Permanently deletes one entry in the trash the session may see; watch events, watchthroughs, seasons, tag and
	 * genre links and unknown markers go with it ({@code ON DELETE CASCADE}). Returns whether a row was deleted.
	 */
	default boolean deletePermanently(SessionContext ctx, UUID id) {
		return delete(DeleteSpecification.where(visibleTo(ctx)).and(inTrash()).and(hasId(id))) > 0;
	}

	/** Permanently deletes everything in the trash the session may see; returns how many entries. */
	default long emptyTrash(SessionContext ctx) {
		return delete(DeleteSpecification.where(visibleTo(ctx)).and(inTrash()));
	}

}
