package com.pmdb.repository.spec;

import com.pmdb.model.entity.CompanyLabel;
import com.pmdb.model.entity.Genre;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;
import java.util.Collection;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/** Building blocks for tag, genre, studio and network queries (all have a {@code name}). */
public final class LabelSpecs {

	/** By name, case-insensitive; the id makes the order stable. */
	public static final Sort BY_NAME = Sort.by(Sort.Order.asc("name").ignoreCase(), Sort.Order.asc("id"));

	private LabelSpecs() {
	}

	/** Name contains {@code q}, case-insensitive; a null or blank {@code q} matches everything. */
	public static <L> Specification<L> nameContains(String q) {
		String needle = q == null ? "" : q.strip().toLowerCase(Locale.ROOT);
		if (needle.isEmpty()) {
			return Specification.unrestricted();
		}
		return (root, query, cb) -> cb.like(cb.lower(root.get("name")), "%" + escapeLike(needle) + "%", '!');
	}

	/**
	 * {@link #nameContains} for a label joined from another root (the Genres page's aggregate, where a Specification's
	 * root is not available): the same match, ignoring case; a null or blank {@code q} matches everything.
	 */
	public static Predicate nameContains(CriteriaBuilder cb, From<?, ?> label, String q) {
		String needle = q == null ? "" : q.strip().toLowerCase(Locale.ROOT);
		if (needle.isEmpty()) {
			return cb.conjunction();
		}
		return cb.like(cb.lower(label.get("name")), "%" + escapeLike(needle) + "%", '!');
	}

	public static <L> Specification<L> hasId(UUID id) {
		return (root, query, cb) -> cb.equal(root.get("id"), id);
	}

	/** Name equals {@code name} ignoring case (upper-cased on both sides in the database, like Spring's IgnoreCase). */
	public static <L> Specification<L> nameEqualsIgnoreCase(String name) {
		return (root, query, cb) -> cb.equal(cb.upper(root.get("name")), cb.upper(cb.literal(name)));
	}

	/** A genre without a TMDB genre id. */
	public static Specification<Genre> tmdbGenreIdIsNull() {
		return (root, query, cb) -> cb.isNull(root.get("tmdbGenreId"));
	}

	/** A genre whose TMDB genre id is one of {@code tmdbGenreIds}. */
	public static Specification<Genre> tmdbGenreIdIn(Collection<Integer> tmdbGenreIds) {
		return (root, query, cb) -> root.get("tmdbGenreId").in(tmdbGenreIds);
	}

	/** A studio or network (step 21) without a TMDB id. */
	public static <L extends CompanyLabel> Specification<L> tmdbIdIsNull() {
		return (root, query, cb) -> cb.isNull(root.get("tmdbId"));
	}

	/** A studio or network (step 21) whose TMDB id is one of {@code tmdbIds}. */
	public static <L extends CompanyLabel> Specification<L> tmdbIdIn(Collection<Integer> tmdbIds) {
		return (root, query, cb) -> root.get("tmdbId").in(tmdbIds);
	}

	private static String escapeLike(String s) {
		return s.replace("!", "!!").replace("%", "!%").replace("_", "!_");
	}

}
