package com.pmdb.repository.spec;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.FieldType;
import com.pmdb.model.field.Operator;
import com.pmdb.model.search.CheckedFilter;
import com.pmdb.model.search.CheckedSearch;
import com.pmdb.model.search.GroupOperator;
import com.pmdb.model.search.SortDirection;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.jpa.domain.PredicateSpecification;
import org.springframework.data.jpa.domain.Specification;

/**
 * Turns a checked search filter ({@link CheckedFilter}) into a JPA Criteria {@link Specification} of entries, built from
 * the blocks in {@link EntrySpecs} and {@link VisibilitySpecs}. The result is only a filter: it is always run through
 * {@code EntryRepository.findLive(ctx, spec, pageable)}, which adds the hidden filter and the trash condition.
 * <ul>
 * <li>Groups: AND / OR of their children.</li>
 * <li>Column fields: comparisons on the column, which only ever see real values (null never matches, also not for
 * NEQ); text compares ignoring case, CONTAINS is a case-insensitive substring. HAS_VALUE = not null, IS_UNKNOWN = null
 * with an unknown marker, IS_MISSING = null without one.</li>
 * <li>Tags and genres: {@code EXISTS} on a label the session may see (in normal mode a hidden label matches nothing,
 * like one that doesn't exist): EQ = has it, NEQ = doesn't have it, IN = has any of them, HAS_VALUE = has any,
 * IS_MISSING = has none (the field-state rule for labels). Names compare ignoring case.</li>
 * <li>Computed fields: correlated subqueries ({@link #COMPUTED_FIELDS}); an entry without data has no value, so only
 * HAS_VALUE (false) and nothing else matches it.</li>
 * <li>Every condition also restricts to the entry types the field applies to, so e.g. IS_MISSING on the runtime never
 * matches a series (the runtime doesn't apply to it, so it isn't missing).</li>
 * </ul>
 */
public final class SpecificationBuilder {

	/** The computed fields this builder knows; a computed field without a case here is a programming error. */
	public static final Set<String> COMPUTED_FIELDS = Set.of("lastWatched", "seasonCount", "totalEpisodes",
			"watchthroughStatus");

	private SpecificationBuilder() {
	}

	/** The filter of a checked tree; null = no restriction. */
	public static Specification<Entry> build(SessionContext ctx, CheckedFilter filter) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return switch (filter) {
			case null -> Specification.unrestricted();
			case CheckedFilter.Group g -> {
				List<Specification<Entry>> children = g.children().stream().map(c -> build(ctx, c)).toList();
				yield g.op() == GroupOperator.AND ? Specification.allOf(children) : Specification.anyOf(children);
			}
			case CheckedFilter.Condition c -> Specification.where(EntrySpecs.appliesTo(c.field().appliesTo()))
				.and(condition(ctx, c));
		};
	}

	/**
	 * The sort of a search: the given orders (entries without a value last, text ignoring case), then title and id as
	 * tie-breakers, so pages are stable.
	 */
	public static Sort sort(List<CheckedSearch.Sort> orders) {
		List<Order> result = new ArrayList<>();
		for (CheckedSearch.Sort s : orders) {
			Order o = (s.dir() == SortDirection.DESC ? Order.desc(s.path()) : Order.asc(s.path())).nullsLast();
			// a reference sorts by the name it points to (composer.name, a left join: entries without one last)
			result.add(s.ignoreCase() ? o.ignoreCase() : o);
		}
		if (orders.stream().noneMatch(s -> s.key().equals("title"))) {
			result.add(Order.asc("title").ignoreCase());
		}
		result.add(Order.asc("id"));
		return Sort.by(result);
	}

	private static Specification<Entry> condition(SessionContext ctx, CheckedFilter.Condition c) {
		FieldMetadata field = c.field();
		return switch (field.kind()) {
			case COLUMN -> column(c);
			case JOIN -> label(ctx, c);
			case REFERENCE -> composer(c);
			case REFERENCE_LIST -> filmmakers(c);
			case COMPUTED -> computed(c);
			case SEARCH -> actor(ctx, c);
		};
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The search-only field actor (step 13, decision D2)
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * "Actor is ...": a role of the entry whose actor's name equals one of the values ignoring case and whose actor the
	 * session may see (normal mode: not hidden; {@code VisibilitySpecs.linkedPersonVisibleTo}), so a hidden actor
	 * matches nothing, exactly like a name no actor has. Names are not unique: any actor of that name matches.
	 */
	private static Specification<Entry> actor(SessionContext ctx, CheckedFilter.Condition c) {
		List<String> names = c.values().stream().map(String.class::cast).toList();
		return switch (c.op()) {
			case EQ, IN -> EntrySpecs.hasActor(ctx, names);
			case NEQ -> Specification.not(EntrySpecs.hasActor(ctx, names));
			case HAS_VALUE -> EntrySpecs.hasActor(ctx, null);
			case IS_MISSING -> Specification.not(EntrySpecs.hasActor(ctx, null));
			default -> throw unsupported(c);
		};
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The composer (step 15, a REFERENCE field)
	// -----------------------------------------------------------------------------------------------------------------

	/** "Composer is ...": the entry's composer's name equals one of the values ignoring case; NEQ includes none. */
	private static Specification<Entry> composer(CheckedFilter.Condition c) {
		List<String> names = c.values().stream().map(String.class::cast).toList();
		return switch (c.op()) {
			case EQ, IN -> EntrySpecs.hasComposer(names);
			case NEQ -> Specification.not(EntrySpecs.hasComposer(names));
			case HAS_VALUE -> EntrySpecs.hasComposer(null);
			case IS_MISSING -> Specification.not(EntrySpecs.hasComposer(null));
			default -> throw unsupported(c);
		};
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Directors and creators (step 20, REFERENCE_LIST fields)
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * "Director / creator is any of ...": the entry's list names someone whose name equals one of the values ignoring
	 * case; HAS_VALUE = the list names anyone, IS_MISSING = it is empty.
	 */
	private static Specification<Entry> filmmakers(CheckedFilter.Condition c) {
		String list = c.field().labelCollection();
		return switch (c.op()) {
			case IN -> EntrySpecs.namesFilmmaker(list, c.values().stream().map(String.class::cast).toList());
			case HAS_VALUE -> EntrySpecs.namesFilmmaker(list, null);
			case IS_MISSING -> Specification.not(EntrySpecs.namesFilmmaker(list, null));
			default -> throw unsupported(c);
		};
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Column fields
	// -----------------------------------------------------------------------------------------------------------------

	private static Specification<Entry> column(CheckedFilter.Condition c) {
		FieldMetadata f = c.field();
		PredicateSpecification<Entry> spec = switch (c.op()) {
			case HAS_VALUE -> EntrySpecs.hasValue(f.path());
			case IS_UNKNOWN -> EntrySpecs.isUnknown(f.key(), f.path());
			case IS_MISSING -> EntrySpecs.isMissing(f.key(), f.path());
			default -> (from, cb) -> compare(cb, from.get(f.path()), f.valueType(), c.op(), c.values());
		};
		return Specification.where(spec);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Tags and genres
	// -----------------------------------------------------------------------------------------------------------------

	private static Specification<Entry> label(SessionContext ctx, CheckedFilter.Condition c) {
		String collection = c.field().labelCollection();
		List<String> names = c.values().stream().map(String.class::cast).toList();
		return switch (c.op()) {
			case EQ, IN -> EntrySpecs.hasLabel(ctx, collection, names);
			case NEQ -> Specification.not(EntrySpecs.hasLabel(ctx, collection, names));
			case HAS_VALUE -> EntrySpecs.hasLabel(ctx, collection, null);
			case IS_MISSING -> Specification.not(EntrySpecs.hasLabel(ctx, collection, null));
			default -> throw unsupported(c);
		};
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Computed fields (see ComputedValuesService for how their values are defined)
	// -----------------------------------------------------------------------------------------------------------------

	private static Specification<Entry> computed(CheckedFilter.Condition c) {
		return switch (c.field().key()) {
			case "lastWatched" -> lastWatched(c);
			case "seasonCount" -> seasons(c, false);
			case "totalEpisodes" -> seasons(c, true);
			case "watchthroughStatus" -> watchthroughStatus(c);
			default -> throw new IllegalStateException("computed field without a search rule: " + c.field().key());
		};
	}

	/** {@code max(watch_event.watched_on)} of the movie. */
	private static Specification<Entry> lastWatched(CheckedFilter.Condition c) {
		return (root, query, cb) -> {
			if (c.op() == Operator.HAS_VALUE) {
				Subquery<Integer> any = query.subquery(Integer.class);
				Root<WatchEvent> w = any.from(WatchEvent.class);
				any.select(cb.literal(1)).where(cb.equal(w.get("entry"), root));
				return cb.exists(any);
			}
			Subquery<LocalDate> latest = query.subquery(LocalDate.class);
			Root<WatchEvent> w = latest.from(WatchEvent.class);
			latest.select(cb.greatest(w.<LocalDate>get("watchedOn"))).where(cb.equal(w.get("entry"), root));
			return compare(cb, latest, FieldType.DATE, c.op(), c.values());
		};
	}

	/**
	 * {@code count(*)} / {@code sum(episode_count)} of the series' seasons. A series without season rows has no value
	 * (not 0), so every comparison also needs a season row.
	 */
	private static Specification<Entry> seasons(CheckedFilter.Condition c, boolean episodes) {
		return (root, query, cb) -> {
			Subquery<Integer> any = query.subquery(Integer.class);
			Root<SeriesSeason> s = any.from(SeriesSeason.class);
			any.select(cb.literal(1)).where(cb.equal(s.get("entryId"), root.get("id")));
			if (c.op() == Operator.HAS_VALUE) {
				return cb.exists(any);
			}
			Subquery<Long> total = query.subquery(Long.class);
			Root<SeriesSeason> t = total.from(SeriesSeason.class);
			total.select(episodes ? cb.sumAsLong(t.get("episodeCount")) : cb.count(t))
				.where(cb.equal(t.get("entryId"), root.get("id")));
			List<Object> longs = c.values().stream().map(v -> (Object) ((Integer) v).longValue()).toList();
			return cb.and(cb.exists(any), compare(cb, total, FieldType.NUMBER, c.op(), longs));
		};
	}

	/**
	 * The status of the series' deciding watchthrough: the IN_PROGRESS one, otherwise the most recently created one.
	 * EXISTS a watchthrough that decides and whose status matches.
	 */
	private static Specification<Entry> watchthroughStatus(CheckedFilter.Condition c) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<Watchthrough> w = sq.from(Watchthrough.class);
			Predicate ofEntry = cb.equal(w.get("entry"), root);
			if (c.op() == Operator.HAS_VALUE) {
				sq.select(cb.literal(1)).where(ofEntry);
				return cb.exists(sq);
			}
			// no IN_PROGRESS watchthrough of this series ...
			Subquery<Integer> running = sq.subquery(Integer.class);
			Root<Watchthrough> r = running.from(Watchthrough.class);
			running.select(cb.literal(1))
				.where(cb.equal(r.get("entry"), root), cb.equal(r.get("status"), WatchthroughStatus.IN_PROGRESS));
			// ... and none created after w
			Subquery<Integer> newer = sq.subquery(Integer.class);
			Root<Watchthrough> n = newer.from(Watchthrough.class);
			newer.select(cb.literal(1))
				.where(cb.equal(n.get("entry"), root), cb.greaterThan(n.get("createdAt"), w.get("createdAt")));
			Predicate deciding = cb.or(cb.equal(w.get("status"), WatchthroughStatus.IN_PROGRESS),
					cb.and(cb.not(cb.exists(running)), cb.not(cb.exists(newer))));
			sq.select(cb.literal(1))
				.where(ofEntry, deciding, compare(cb, w.get("status"), FieldType.ENUM, c.op(), c.values()));
			return cb.exists(sq);
		};
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Comparisons
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * {@code expr op values} for a value of the given type. SQL comparisons with null are never true, so entries
	 * without a value never match a comparison (also not NEQ).
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static Predicate compare(CriteriaBuilder cb, Expression<?> expr, FieldType type, Operator op,
			List<Object> values) {
		if (type == FieldType.TEXT || type == FieldType.LONG_TEXT) {
			Expression<String> lower = cb.lower((Expression<String>) expr);
			List<String> texts = values.stream().map(v -> ((String) v).toLowerCase(Locale.ROOT)).toList();
			return switch (op) {
				case EQ -> cb.equal(lower, texts.getFirst());
				case NEQ -> cb.notEqual(lower, texts.getFirst());
				case IN -> lower.in(texts);
				case CONTAINS -> cb.like(lower, "%" + escapeLike(texts.getFirst()) + "%", '!');
				default -> throw unsupported(type, op);
			};
		}
		List<Object> typed = type == FieldType.ENUM ? values.stream().map(v -> enumValue(expr, (String) v)).toList()
				: values;
		Expression<Comparable> e = (Expression<Comparable>) expr;
		return switch (op) {
			case EQ -> cb.equal(e, typed.getFirst());
			case NEQ -> cb.notEqual(e, typed.getFirst());
			case IN -> e.in(typed);
			case LT -> cb.lessThan(e, (Comparable) typed.getFirst());
			case LTE -> cb.lessThanOrEqualTo(e, (Comparable) typed.getFirst());
			case GT -> cb.greaterThan(e, (Comparable) typed.getFirst());
			case GTE -> cb.greaterThanOrEqualTo(e, (Comparable) typed.getFirst());
			case BETWEEN -> cb.between(e, (Comparable) typed.get(0), (Comparable) typed.get(1));
			default -> throw unsupported(type, op);
		};
	}

	/** The Java enum constant for a checked constant name, from the attribute's own enum type. */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static Object enumValue(Expression<?> expr, String name) {
		return Enum.valueOf((Class<? extends Enum>) expr.getJavaType(), name);
	}

	private static String escapeLike(String s) {
		return s.replace("!", "!!").replace("%", "!%").replace("_", "!_");
	}

	private static IllegalStateException unsupported(CheckedFilter.Condition c) {
		return new IllegalStateException(c.op() + " is not supported for " + c.field().key());
	}

	private static IllegalStateException unsupported(FieldType type, Operator op) {
		return new IllegalStateException(op + " is not supported for " + type);
	}

}
