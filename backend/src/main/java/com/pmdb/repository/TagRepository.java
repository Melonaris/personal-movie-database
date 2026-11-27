package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.tagVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Tag;
import com.pmdb.repository.spec.LabelSpecs;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Tags. Read only through the methods that take a {@link SessionContext}; they add
 * {@code VisibilitySpecs.tagVisibleTo(ctx)}.
 */
public interface TagRepository extends JpaRepository<Tag, UUID>, JpaSpecificationExecutor<Tag>, TagAggregates {

	/** Tags whose name contains {@code q} (case-insensitive), sorted by name, at most {@code limit}. */
	default List<Tag> search(SessionContext ctx, String q, int limit) {
		return findBy(Specification.where(tagVisibleTo(ctx)).and(LabelSpecs.nameContains(q)),
				query -> query.sortBy(LabelSpecs.BY_NAME).limit(Math.clamp(limit, 1, 500)).all());
	}

	/** A tag the session may see. */
	default Optional<Tag> find(SessionContext ctx, UUID id) {
		return findOne(Specification.where(tagVisibleTo(ctx)).and(LabelSpecs.hasId(id)));
	}

	/**
	 * A tag with this name ignoring case and this hidden flag, for linking it to an entry (review R12: names are
	 * compared ignoring case everywhere). Hidden tags are only ever found for a full session; a visible tag is found in
	 * either mode. Case duplicates from before R12 can exist (until R25); then the one with the lowest id is taken.
	 */
	default Optional<Tag> findNamed(SessionContext ctx, String name, boolean hidden) {
		if (hidden && !ctx.fullAccess()) {
			return Optional.empty();
		}
		return findFirstByNameIgnoreCaseAndHiddenOrderByIdAsc(name, hidden);
	}

	/** Use {@link #findNamed}. */
	Optional<Tag> findFirstByNameIgnoreCaseAndHiddenOrderByIdAsc(String name, boolean hidden);

	/**
	 * Full mode only: moves every entry link of {@code source} to {@code target} (an entry that has both keeps one
	 * link) and deletes {@code source}. Used when hiding or unhiding a tag whose (name, hidden) twin already exists.
	 */
	default void merge(SessionContext ctx, Tag source, Tag target) {
		if (!ctx.fullAccess()) {
			throw new IllegalStateException("full access only");
		}
		relinkEntries(source.getId(), target.getId());
		deleteTag(source.getId());
	}

	/** Full mode only: deletes the tag; its links to every entry go with it (cascade). */
	default void remove(SessionContext ctx, Tag tag) {
		if (!ctx.fullAccess()) {
			throw new IllegalStateException("full access only");
		}
		deleteTag(tag.getId());
	}

	/** Use {@link #merge}. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = "insert into entry_tag (entry_id, tag_id) select entry_id, :target from entry_tag"
			+ " where tag_id = :source on conflict do nothing")
	void relinkEntries(UUID source, UUID target);

	/** Use {@link #merge}. Deletes the tag and, by cascade, its links. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = "delete from tag where id = :id")
	void deleteTag(UUID id);

}
