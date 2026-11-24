package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.Operator;
import com.pmdb.model.search.CheckedFilter;
import com.pmdb.model.search.CheckedSearch;
import com.pmdb.model.search.SearchFilter;
import com.pmdb.model.search.SearchQuery;
import com.pmdb.model.search.SortDirection;
import com.pmdb.model.search.SortOnlyKey;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.spec.SpecificationBuilder;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The dynamic search ({@code POST /api/entries/search}). The client's filter tree is checked against the field
 * metadata of the session's mode before any query is built:
 * <ul>
 * <li>only fields the mode knows are accepted; in normal mode a full-access-only field ({@code hidden}) is rejected with
 * exactly the error of a field that doesn't exist</li>
 * <li>only the operators the field offers ({@link FieldMetadata#operators()}), and values converted to the field's
 * value type (one value, {@code [from, to]} for BETWEEN, a list for IN, none for the field-state operators)</li>
 * <li>sort orders are sortable fields or the three sort-only keys of {@link SortOnlyKey} (not fields: not in
 * {@code /api/fields}, never a condition)</li>
 * <li>the tree is capped at {@link #MAX_DEPTH} levels and {@link #MAX_NODES} nodes; empty groups place no
 * restriction</li>
 * </ul>
 * Errors are a {@link FieldValidationException} keyed by the position in the request, e.g.
 * {@code filter.children[1].value}; messages only describe what the client sent.
 */
@Service
@Transactional(readOnly = true)
public class SearchService {

	/** Levels of the filter tree, counting the root as level 1. */
	public static final int MAX_DEPTH = 6;

	/** Groups and conditions in the whole tree. */
	public static final int MAX_NODES = 100;

	/** Values of one IN condition. */
	public static final int MAX_VALUES = 100;

	/** Characters of one text value. */
	public static final int MAX_TEXT = 200;

	/** Sort orders of one search. */
	public static final int MAX_SORTS = 3;

	public static final int DEFAULT_SIZE = 50;

	static final String UNKNOWN_FIELD = "is not a known field";

	private final FieldMetadataService metadata;

	private final EntryRepository entries;

	private final EntryService entryService;

	public SearchService(FieldMetadataService metadata, EntryRepository entries, EntryService entryService) {
		this.metadata = metadata;
		this.entries = entries;
		this.entryService = entryService;
	}

	/**
	 * One page of the entries the session may see that match the query, with the same labels, computed values and
	 * field states as the list. The tree becomes a Specification ({@link SpecificationBuilder}) that runs through
	 * {@link EntryRepository#findLive(SessionContext, Specification, Pageable)}, which always adds the hidden filter
	 * and the trash condition; the page's total counts the same entries, so hidden ones are never counted in normal
	 * mode.
	 */
	public Page<EntryWithStates> search(SessionContext ctx, SearchQuery query) {
		CheckedSearch checked = check(ctx, query);
		Specification<Entry> filter = SpecificationBuilder.build(ctx, checked.filter());
		Pageable pageable = PageRequest.of(checked.page(), checked.size(), SpecificationBuilder.sort(checked.sort()));
		return entryService.withStates(ctx, entries.findLive(ctx, filter, pageable));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checking the request
	// -----------------------------------------------------------------------------------------------------------------

	/** Checks the whole query for the session's mode; throws {@link FieldValidationException} listing every problem. */
	public CheckedSearch check(SessionContext ctx, SearchQuery query) {
		boolean full = ctx.fullAccess();
		Map<String, String> errors = new LinkedHashMap<>();
		CheckedFilter filter = null;
		if (query.filter() != null) {
			int[] nodes = { 0 };
			if (!withinLimits(query.filter(), 1, nodes)) {
				errors.put("filter", "must have at most " + MAX_NODES + " conditions and groups and at most "
						+ MAX_DEPTH + " levels");
			}
			else {
				filter = checkNode(query.filter(), "filter", full, errors);
			}
		}
		List<CheckedSearch.Sort> sort = checkSort(query.sort(), full, errors);
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		int page = query.page() == null ? 0 : Math.max(0, query.page());
		int size = query.size() == null ? DEFAULT_SIZE : Math.clamp(query.size(), 1, EntryListQuery.MAX_SIZE);
		return new CheckedSearch(filter, sort, page, size);
	}

	/** Counts nodes and levels; stops descending as soon as a limit is exceeded. */
	private static boolean withinLimits(SearchFilter node, int depth, int[] nodes) {
		nodes[0]++;
		if (depth > MAX_DEPTH || nodes[0] > MAX_NODES) {
			return false;
		}
		if (node instanceof SearchFilter.Group g) {
			for (SearchFilter child : g.children()) {
				if (child != null && !withinLimits(child, depth + 1, nodes)) {
					return false;
				}
			}
		}
		return true;
	}

	/** The checked node, or null if it places no restriction (an empty group) or has errors. */
	private CheckedFilter checkNode(SearchFilter node, String path, boolean full, Map<String, String> errors) {
		return switch (node) {
			case null -> {
				errors.put(path, "must be a condition or a group");
				yield null;
			}
			case SearchFilter.Group g -> checkGroup(g, path, full, errors);
			case SearchFilter.Condition c -> checkCondition(c, path, full, errors);
		};
	}

	private CheckedFilter checkGroup(SearchFilter.Group group, String path, boolean full, Map<String, String> errors) {
		if (group.op() == null) {
			errors.put(path + ".op", "must be AND or OR");
		}
		List<CheckedFilter> children = new ArrayList<>();
		for (int i = 0; i < group.children().size(); i++) {
			CheckedFilter child = checkNode(group.children().get(i), path + ".children[" + i + "]", full, errors);
			if (child != null) {
				children.add(child);
			}
		}
		if (group.op() == null || children.isEmpty()) {
			return null; // an empty group places no restriction
		}
		return children.size() == 1 ? children.getFirst() : new CheckedFilter.Group(group.op(), children);
	}

	private CheckedFilter checkCondition(SearchFilter.Condition c, String path, boolean full,
			Map<String, String> errors) {
		FieldMetadata field = findField(c.field(), path + ".field", full, errors);
		if (field == null) {
			return null;
		}
		if (field.operators().isEmpty()) {
			errors.put(path + ".field", field.label() + " can't be searched");
			return null;
		}
		Operator op = c.cmp();
		if (op == null) {
			errors.put(path + ".cmp", "is required");
			return null;
		}
		if (!field.operators().contains(op)) {
			errors.put(path + ".cmp", field.label() + " does not support " + op);
			return null;
		}
		try {
			return new CheckedFilter.Condition(field, op, values(field, op, c.value()));
		}
		catch (BadValue e) {
			errors.put(path + ".value", e.getMessage());
			return null;
		}
	}

	/**
	 * The field of the session's mode, or null with an error. A full-access-only key in normal mode gets exactly the
	 * error of a key that doesn't exist.
	 */
	private FieldMetadata findField(String key, String path, boolean full, Map<String, String> errors) {
		if (key == null || key.isBlank()) {
			errors.put(path, "is required");
			return null;
		}
		FieldMetadata field = metadata.find(key, full).orElse(null);
		if (field == null) {
			errors.put(path, UNKNOWN_FIELD);
		}
		return field;
	}

	private List<CheckedSearch.Sort> checkSort(List<SearchQuery.Sort> sort, boolean full, Map<String, String> errors) {
		if (sort.size() > MAX_SORTS) {
			errors.put("sort", "must have at most " + MAX_SORTS + " orders");
			return List.of();
		}
		List<CheckedSearch.Sort> result = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < sort.size(); i++) {
			String path = "sort[" + i + "]";
			SearchQuery.Sort s = sort.get(i);
			if (s == null) {
				errors.put(path, "must be a sort order");
				continue;
			}
			SortOnlyKey only = SortOnlyKey.find(s.field()).orElse(null);
			if (only != null) {
				if (seen.add(only.key())) {
					result.add(CheckedSearch.Sort.of(only, s.dir() == null ? SortDirection.ASC : s.dir()));
				}
				else {
					errors.put(path + ".field", only.key() + " is listed twice");
				}
				continue;
			}
			FieldMetadata field = findField(s.field(), path + ".field", full, errors);
			if (field == null) {
				continue;
			}
			if (!field.sortable()) {
				errors.put(path + ".field", field.label() + " can't be used for sorting");
			}
			else if (!seen.add(field.key())) {
				errors.put(path + ".field", field.label() + " is listed twice");
			}
			else {
				result.add(CheckedSearch.Sort.of(field, s.dir() == null ? SortDirection.ASC : s.dir()));
			}
		}
		return result;
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Values
	// -----------------------------------------------------------------------------------------------------------------

	/** A rejected value; the message is what the client sees. */
	private static final class BadValue extends RuntimeException {

		BadValue(String message) {
			super(message, null, false, false);
		}

	}

	/** The operator's values, converted to the field's value type. */
	private static List<Object> values(FieldMetadata field, Operator op, Object raw) {
		return switch (op) {
			case HAS_VALUE, IS_UNKNOWN, IS_MISSING -> {
				if (raw != null) {
					throw new BadValue("must be left out for " + op);
				}
				yield List.of();
			}
			case BETWEEN -> {
				if (!(raw instanceof List<?> list) || list.size() != 2 || list.stream().anyMatch(Objects::isNull)) {
					throw new BadValue("must be a list of two values [from, to] for BETWEEN");
				}
				Object from = convert(field, list.get(0));
				Object to = convert(field, list.get(1));
				if (compare(from, to) > 0) {
					throw new BadValue("must not have a 'from' after its 'to'");
				}
				yield List.of(from, to);
			}
			case IN -> {
				if (!(raw instanceof List<?> list) || list.isEmpty()) {
					throw new BadValue("must be a non-empty list for IN");
				}
				if (list.size() > MAX_VALUES) {
					throw new BadValue("must have at most " + MAX_VALUES + " values");
				}
				Set<Object> converted = new LinkedHashSet<>();
				for (Object v : list) {
					if (v == null) {
						throw new BadValue("must not contain empty values");
					}
					converted.add(convert(field, v));
				}
				yield List.copyOf(converted);
			}
			default -> {
				if (raw == null) {
					throw new BadValue("is required for " + op);
				}
				if (raw instanceof List<?> || raw instanceof Map<?, ?>) {
					throw new BadValue("must be a single value for " + op);
				}
				yield List.of(convert(field, raw));
			}
		};
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static int compare(Object a, Object b) {
		return ((Comparable) a).compareTo(b);
	}

	/** One value in the field's value type. */
	private static Object convert(FieldMetadata field, Object raw) {
		String label = field.label();
		return switch (field.valueType()) {
			// TRAILER (step 16) is never searchable; it would compare as text
			case TEXT, LONG_TEXT, MULTI, REFERENCE, REFERENCE_LIST, TRAILER -> {
				if (!(raw instanceof String s) || s.isBlank()) {
					throw new BadValue(label + " must be a non-empty text");
				}
				String text = s.strip();
				if (text.length() > MAX_TEXT) {
					throw new BadValue(label + " must be at most " + MAX_TEXT + " characters");
				}
				yield text;
			}
			case NUMBER, DURATION -> {
				Integer n = wholeNumber(raw);
				if (n == null) {
					throw new BadValue(label + " must be a whole number");
				}
				yield n;
			}
			case DATE -> {
				try {
					if (raw instanceof String s) {
						yield LocalDate.parse(s.strip());
					}
				}
				catch (DateTimeParseException e) {
					// reported below
				}
				throw new BadValue(label + " must be a date (YYYY-MM-DD)");
			}
			case ENUM -> {
				if (raw instanceof String s && field.enumValues().contains(s)) {
					yield s;
				}
				throw new BadValue(label + " must be one of " + String.join(", ", field.enumValues()));
			}
			case BOOLEAN -> {
				if (raw instanceof Boolean b) {
					yield b;
				}
				if (raw instanceof String s && (s.equals("true") || s.equals("false"))) {
					yield Boolean.valueOf(s);
				}
				throw new BadValue(label + " must be true or false");
			}
			case COMPUTED -> throw new IllegalStateException("a value type is never COMPUTED: " + field.key());
		};
	}

	/** An int from a JSON number (or numeric text) without a fraction; null if it isn't one. */
	private static Integer wholeNumber(Object raw) {
		try {
			BigDecimal d = switch (raw) {
				case Integer i -> BigDecimal.valueOf(i);
				case Long l -> BigDecimal.valueOf(l);
				case Short s -> BigDecimal.valueOf(s);
				case Byte b -> BigDecimal.valueOf(b);
				case BigInteger b -> new BigDecimal(b);
				case BigDecimal b -> b;
				case Double v -> Double.isFinite(v) ? BigDecimal.valueOf(v) : null;
				case Float v -> Float.isFinite(v) ? BigDecimal.valueOf(v) : null;
				case String s -> new BigDecimal(s.strip());
				default -> null;
			};
			return d == null ? null : d.intValueExact();
		}
		catch (NumberFormatException | ArithmeticException e) {
			return null;
		}
	}

}
