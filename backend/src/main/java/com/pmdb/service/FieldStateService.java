package com.pmdb.service;

import com.pmdb.exception.FieldMappingException;
import com.pmdb.model.ComputedValues;
import com.pmdb.model.EntryInput;
import com.pmdb.model.VisibleLabels;
import com.pmdb.model.entity.CompanyLabel;
import com.pmdb.model.entity.Composer;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.field.FieldKind;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.FieldState;
import com.pmdb.model.field.FieldType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Field states on typed entities: combines column values and unknown markers into KNOWN / UNKNOWN / MISSING, and
 * keeps them consistent on writes:
 * <ul>
 * <li>setting a value deletes the marker</li>
 * <li>marking unknown sets the column to null and inserts the marker</li>
 * <li>clearing a value (a present key with null, without unknown) makes it MISSING again</li>
 * </ul>
 * The service changes the managed {@link Entry} in memory; the caller's transaction writes columns and markers
 * together.
 * <p>
 * Every column is listed once in {@link #COLUMNS}, with method references for reading, writing and taking its value
 * from an {@link EntryInput}. No reflection. At startup the table is checked against the field metadata, so a column
 * field without an accessor (or the other way round) stops the app.
 * <p>
 * Tags and genres are validated here, but written by {@link LabelService}, which keeps hidden links; the composer
 * (step 15) likewise by {@link ComposerService}, directors and creators (step 20) by {@link FilmmakerService}. Computed fields
 * are read from {@link ComputedValues} and are never written. {@code fullAccess=false} means normal mode:
 * full-access-only fields (the {@code hidden} flag) behave as if they didn't exist.
 */
@Service
public class FieldStateService {

	/** One column field: how to read it from the entity, write it, and take its value from an input. */
	private record Column<T>(String key, Function<Entry, T> get, BiConsumer<Entry, T> set,
			Function<EntryInput, T> input) {
	}

	private static <T> Column<T> column(String key, Function<Entry, T> get, BiConsumer<Entry, T> set,
			Function<EntryInput, T> input) {
		return new Column<>(key, get, set, input);
	}

	/** Adding a column field: one line here (see docs/architecture.md, "Checklist: adding a new field"). */
	private static final Map<String, Column<?>> COLUMNS = table(
			column("type", Entry::getType, Entry::setType, EntryInput::type),
			column("status", Entry::getStatus, Entry::setStatus, EntryInput::status),
			column("title", Entry::getTitle, Entry::setTitle, EntryInput::title),
			column("originalTitle", Entry::getOriginalTitle, Entry::setOriginalTitle, EntryInput::originalTitle),
			column("releaseDate", Entry::getReleaseDate, Entry::setReleaseDate, EntryInput::releaseDate),
			column("description", Entry::getDescription, Entry::setDescription, EntryInput::description),
			column("posterPath", Entry::getPosterPath, Entry::setPosterPath, EntryInput::posterPath),
			column("tmdbId", Entry::getTmdbId, Entry::setTmdbId, EntryInput::tmdbId),
			column("runtimeMinutes", Entry::getRuntimeMinutes, Entry::setRuntimeMinutes, EntryInput::runtimeMinutes),
			column("seriesStatus", Entry::getSeriesStatus, Entry::setSeriesStatus, EntryInput::seriesStatus),
			column("rating", Entry::getRating, Entry::setRating, EntryInput::rating),
			column("trailer", Entry::getTrailer, Entry::setTrailer, EntryInput::trailer),
			// written by the entry service (full mode only), never through the generic path
			column("hidden", Entry::isHidden, Entry::setHidden, EntryInput::hidden));

	/** The computed fields and where their value comes from. */
	private static final Map<String, Function<ComputedValues, Object>> COMPUTED = Map.of(
			"lastWatched", ComputedValues::lastWatched,
			"seasonCount", ComputedValues::seasonCount,
			"totalEpisodes", ComputedValues::totalEpisodes,
			"watchthroughStatus", ComputedValues::watchthroughStatus);

	private final FieldMetadataService metadata;

	public FieldStateService(FieldMetadataService metadata) {
		this.metadata = metadata;
		checkTables(metadata.fields(true));
	}

	private static Map<String, Column<?>> table(Column<?>... columns) {
		Map<String, Column<?>> result = new LinkedHashMap<>();
		for (Column<?> c : columns) {
			result.put(c.key(), c);
		}
		return result;
	}

	/** Every column / computed field of the metadata has an accessor here, and vice versa. */
	static void checkTables(List<FieldMetadata> fields) {
		List<String> errors = new ArrayList<>();
		compare(errors, "column", keysOf(fields, FieldKind.COLUMN), COLUMNS.keySet());
		compare(errors, "computed", keysOf(fields, FieldKind.COMPUTED), COMPUTED.keySet());
		if (!errors.isEmpty()) {
			throw new FieldMappingException("FieldStateService accessors do not match the field metadata:\n  - "
					+ String.join("\n  - ", errors));
		}
	}

	private static Set<String> keysOf(List<FieldMetadata> fields, FieldKind kind) {
		return fields.stream().filter(f -> f.kind() == kind).map(FieldMetadata::key).collect(Collectors.toSet());
	}

	private static void compare(List<String> errors, String what, Set<String> declared, Set<String> accessors) {
		new TreeSet<>(declared).stream()
			.filter(k -> !accessors.contains(k))
			.forEach(k -> errors.add("'" + k + "' is a " + what + " field without an accessor in FieldStateService"));
		new TreeSet<>(accessors).stream()
			.filter(k -> !declared.contains(k))
			.forEach(k -> errors.add("'" + k + "' has a " + what + " accessor but is no " + what + " field"));
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Reading
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * The state of every field of the session's mode that applies to the entry's type, in metadata order. Label fields
	 * (tags, genres, studios, networks) are KNOWN when the entry has at least one label the session may see
	 * ({@code labels} are already filtered), so an entry whose only tags are hidden looks exactly like one without tags.
	 */
	public Map<String, FieldState> states(Entry entry, VisibleLabels labels, ComputedValues computed,
			boolean fullAccess) {
		Map<String, FieldState> result = new LinkedHashMap<>();
		for (FieldMetadata f : metadata.fieldsFor(entry.getType(), fullAccess)) {
			if (!f.hasState()) {
				continue; // search-only fields have no state (step 13, D2)
			}
			result.put(f.key(), switch (f.kind()) {
				case COLUMN -> columnState(entry, f.key());
				case JOIN -> labels.of(f.key()).isEmpty() ? FieldState.MISSING : FieldState.KNOWN;
				// the composer (step 15) has no hidden flag: an entry the session sees shows its composer
				case REFERENCE -> entry.getComposer() == null ? FieldState.MISSING : FieldState.KNOWN;
				// directors and creators (step 20) have no hidden flag either
				case REFERENCE_LIST -> FilmmakerList.of(f.key()).list.apply(entry).isEmpty() ? FieldState.MISSING
						: FieldState.KNOWN;
				case COMPUTED -> COMPUTED.get(f.key()).apply(computed) == null ? FieldState.MISSING : FieldState.KNOWN;
				case SEARCH -> throw new IllegalStateException("search-only field " + f.key() + " has no state");
			});
		}
		return result;
	}

	/**
	 * Watch tracking sets the status to WATCHED (a viewing was logged, a watchthrough started), from WANT_TO_WATCH or
	 * from null, and removes an unknown marker on it. Nothing changes if the entry is WATCHED already.
	 */
	public void markWatched(Entry entry) {
		if (entry.getStatus() == EntryStatus.WATCHED) {
			return;
		}
		entry.setStatus(EntryStatus.WATCHED);
		entry.removeUnknownMarker("status");
		entry.touch();
	}

	/** KNOWN = value; UNKNOWN = null with a marker; MISSING = null without one. */
	public FieldState columnState(Entry entry, String key) {
		if (COLUMNS.get(key).get().apply(entry) != null) {
			return FieldState.KNOWN;
		}
		return entry.getUnknownFields().contains(key) ? FieldState.UNKNOWN : FieldState.MISSING;
	}

	/**
	 * Fields that create a task ({@link FieldMetadata#createsTask()}) and are MISSING in {@code states}. For an existing
	 * entry these are its open task; a new entry must have none before it can be saved.
	 */
	public List<FieldMetadata> missingInput(EntryType type, Map<String, FieldState> states, boolean fullAccess) {
		return metadata.fieldsFor(type, fullAccess)
			.stream()
			.filter(f -> f.createsTask() && states.get(f.key()) == FieldState.MISSING)
			.toList();
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Writing
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * Validates a write against the field rules and returns the column changes to make. Every problem is added to
	 * {@code errors} (field key → message); nothing changes until the caller runs the result, which it must only do
	 * when there are no errors. Only fields the input mentions are touched; on create ({@code creating}) a required
	 * field the input doesn't mention is an error too.
	 */
	public Runnable prepare(Entry entry, EntryInput input, boolean fullAccess, boolean creating,
			Map<String, String> errors) {
		for (String key : input.unknownFields()) {
			if (metadata.find(key, fullAccess).isEmpty()) {
				// in normal mode "hidden" lands here too: exactly like a key that doesn't exist
				errors.put(key, "unknown field");
			}
		}
		List<Runnable> changes = new ArrayList<>();
		for (FieldMetadata f : metadata.fields(fullAccess)) {
			boolean unknown = input.unknownFields().contains(f.key());
			if (!input.mentions(f.key())) {
				if (creating && f.required() && f.kind() == FieldKind.COLUMN && !f.fullAccessOnly()) {
					errors.put(f.key(), f.label() + " is required");
				}
				continue;
			}
			if (f.readOnly()) {
				errors.put(f.key(), f.label() + " is read-only");
			}
			else if (f.fullAccessOnly()) {
				// the hidden flag: always has a value, written by the entry service in full mode only
				if (unknown) {
					errors.put(f.key(), f.label() + " is required");
				}
			}
			else if (!f.appliesTo(entry.getType())) {
				errors.put(f.key(), f.label() + " does not apply to " + entry.getType());
			}
			else if (f.kind() == FieldKind.JOIN) {
				validateLabels(f, input, unknown, errors);
			}
			else if (f.kind() == FieldKind.REFERENCE) {
				validateComposer(f, input, unknown, errors);
			}
			else if (f.kind() == FieldKind.REFERENCE_LIST) {
				validateFilmmakers(f, input, unknown, errors);
			}
			else {
				changes.add(prepareColumn(entry, f, COLUMNS.get(f.key()), input, unknown, errors));
			}
		}
		return () -> changes.forEach(Runnable::run);
	}

	private static void validateLabels(FieldMetadata f, EntryInput input, boolean unknown,
			Map<String, String> errors) {
		if (unknown) {
			errors.put(f.key(), f.label() + " can't be unknown; leave them empty instead");
			return;
		}
		List<String> names = switch (f.key()) {
			case "tag" -> input.tags();
			case "genre" -> input.genres();
			case "studio" -> input.studios();
			case "network" -> input.networks();
			default -> throw new IllegalStateException("not a label field: " + f.key());
		};
		if (names != null && names.stream().anyMatch(n -> n == null || n.isBlank())) {
			errors.put(f.key(), f.label() + " must be a list of names");
		}
		else if (names != null && CompanyLabel.KEYS.contains(f.key())
				&& names.stream().anyMatch(n -> n.strip().length() > CompanyLabel.MAX_NAME)) {
			// step 21: studios and networks have the database's name length (V9)
			errors.put(f.key(), f.label() + " names must be at most " + CompanyLabel.MAX_NAME + " characters");
		}
	}

	/**
	 * The composer (step 15): a name of at most {@link Composer#MAX_NAME} characters after trimming, or a TMDB composer,
	 * not both; never unknown. Written by {@link ComposerService}.
	 */
	private static void validateComposer(FieldMetadata f, EntryInput input, boolean unknown, Map<String, String> errors) {
		if (unknown) {
			errors.put(f.key(), f.label() + " can't be unknown; leave it empty instead");
		}
		else if (input.composer() != null && !input.composer().isBlank() && input.tmdbComposerId() != null) {
			errors.put(f.key(), "send either composer or tmdbComposerId");
		}
		else if (input.composer() != null && input.composer().strip().length() > Composer.MAX_NAME) {
			errors.put(f.key(), f.label() + " must be at most " + Composer.MAX_NAME + " characters");
		}
	}

	/**
	 * Directors and creators (step 20): the name rules of {@link FilmmakerService#validate} (never unknown, names or
	 * TMDB ids, lengths, at most 20). Written by {@link FilmmakerService}.
	 */
	private static void validateFilmmakers(FieldMetadata f, EntryInput input, boolean unknown,
			Map<String, String> errors) {
		FilmmakerService.validate(f.key(), f.label(), input, unknown, errors);
	}

	private <T> Runnable prepareColumn(Entry e, FieldMetadata f, Column<T> c, EntryInput input, boolean unknown,
			Map<String, String> errors) {
		T given = normalize(f, c.input().apply(input));
		String key = f.key();
		boolean trailer = given instanceof String && f.valueType() == FieldType.TRAILER;
		// step 16: a YouTube link or key, stored as the key
		@SuppressWarnings("unchecked")
		T value = trailer ? (T) TrailerLinks.key((String) given) : given;
		if (trailer && value == null) {
			errors.put(key, f.label() + " " + TrailerLinks.MESSAGE);
			return () -> {
			};
		}
		if (f.required() && (unknown || value == null)) {
			errors.put(key, f.label() + " is required");
			return () -> {
			};
		}
		if (unknown && value != null) {
			errors.put(key, f.label() + " can't have a value and be unknown at the same time");
			return () -> {
			};
		}
		if (key.equals("type") && e.getId() != null && value != e.getType()) {
			errors.put(key, "the type of an existing entry cannot be changed");
			return () -> {
			};
		}
		String outOfBounds = value instanceof Integer i ? checkBounds(f, i) : null;
		if (outOfBounds != null) {
			errors.put(key, outOfBounds);
			return () -> {
			};
		}
		if (value != null) {
			return () -> {
				c.set().accept(e, value);
				e.removeUnknownMarker(key);
			};
		}
		if (unknown) {
			return () -> {
				c.set().accept(e, null);
				e.addUnknownMarker(key);
			};
		}
		return () -> {
			c.set().accept(e, null);
			e.removeUnknownMarker(key);
		};
	}

	/** TEXT is trimmed; blank text counts as empty (it clears the field). */
	@SuppressWarnings("unchecked")
	private static <T> T normalize(FieldMetadata f, T value) {
		if (value instanceof String s) {
			// a trailer link is blank by TrailerLinks' trimming (up to U+0020, like the frontend), other text by isBlank
			if (f.valueType() == FieldType.TRAILER ? s.trim().isEmpty() : s.isBlank()) {
				return null;
			}
			return f.valueType() == FieldType.TEXT ? (T) s.strip() : value;
		}
		return value;
	}

	private static String checkBounds(FieldMetadata f, int value) {
		if (f.min() != null && value < f.min()) {
			return f.label() + " must be at least " + f.min();
		}
		if (f.max() != null && value > f.max()) {
			return f.label() + " must be at most " + f.max();
		}
		return null;
	}

}
