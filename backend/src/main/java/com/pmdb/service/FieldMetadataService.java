package com.pmdb.service;

import com.pmdb.exception.FieldMappingException;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.model.field.EntryField;
import com.pmdb.model.field.FieldKind;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.FieldType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * The list of all entry fields, as metadata: the {@code @EntryField} columns of {@link Entry} (read from the
 * annotations at startup), plus the join fields (tags, genres) and the read-only computed fields, registered by hand
 * below. Used by {@code GET /api/fields}, validation, search and tasks. It never reads or writes entity values.
 * <p>
 * Whether a field needs input (creates a task when empty) is configured in the annotation ({@code needsInput}), or in
 * {@link #handRegistered()} for the hand-registered fields. There is no table to keep in step with it: a change takes
 * effect on the next start.
 * <p>
 * Fields marked {@code fullAccessOnly} (the {@code hidden} flag) only exist in full mode: the
 * {@code fullAccess=false} lookups behave exactly as if the field did not exist.
 */
@Service
public class FieldMetadataService {

	private final Map<String, FieldMetadata> fields;

	public FieldMetadataService() {
		this(Entry.class);
	}

	/** Reads the annotations of {@code entityClass} and adds the hand-registered fields. */
	FieldMetadataService(Class<?> entityClass) {
		List<FieldMetadata> declared = new ArrayList<>(scan(entityClass));
		declared.addAll(handRegistered());
		this.fields = index(declared);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Lookups
	// ---------------------------------------------------------------------------------------------------------------

	/** All fields of the given mode, in display order. */
	public List<FieldMetadata> fields(boolean fullAccess) {
		return fields.values().stream().filter(f -> fullAccess || !f.fullAccessOnly()).toList();
	}

	/** Fields of the given mode that apply to an entry type. */
	public List<FieldMetadata> fieldsFor(EntryType type, boolean fullAccess) {
		return fields(fullAccess).stream().filter(f -> f.appliesTo(type)).toList();
	}

	/** A field of the given mode. In normal mode, a full-access-only key is reported exactly like a missing key. */
	public Optional<FieldMetadata> find(String key, boolean fullAccess) {
		FieldMetadata f = fields.get(key);
		if (f == null || (f.fullAccessOnly() && !fullAccess)) {
			return Optional.empty();
		}
		return Optional.of(f);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Hand-registered fields
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * Join, reference and computed fields. They have no basic column on {@code entry}, so there is no annotation to read
	 * ({@code composer} is a foreign key, step 15; {@code director} / {@code creator} are ordered link tables, step 20).
	 * Their {@code needsInput} is false: an empty label, reference or computed value is normal (the {@code false} in
	 * each constructor call below).
	 */
	static List<FieldMetadata> handRegistered() {
		return List.of(join("genre", "Genres", AppliesTo.ALL, "genres.name"), join("tag", "Tags", AppliesTo.ALL, "tags.name"),
				// step 21: studios (TMDB's production companies) and a series' networks, labels like genres
				join("studio", "Studio", AppliesTo.ALL, "studios.name"),
				join("network", "Network", AppliesTo.SERIES, "networks.name"),
				// step 15: one composer per entry, named by its name
				new FieldMetadata("composer", "Composer", FieldType.REFERENCE, FieldType.REFERENCE, FieldKind.REFERENCE,
						AppliesTo.ALL, true, false, false, null, null, List.of(), false, "composer.name"),
				// step 20: a movie's directors and a series' creators, ordered lists of names (one filmmaker table)
				referenceList("director", "Director", AppliesTo.MOVIE, "directors.name"),
				referenceList("creator", "Creator", AppliesTo.SERIES, "creators.name"),
				// step 13, decision D2: "actor is ..." in the search only
				new FieldMetadata("actor", "Actor", FieldType.MULTI, FieldType.MULTI, FieldKind.SEARCH, AppliesTo.ALL,
						true, false, false, null, null, List.of(), false, null),
				computed("lastWatched", "Last watched", FieldType.DATE, AppliesTo.MOVIE, List.of()),
				computed("seasonCount", "Seasons", FieldType.NUMBER, AppliesTo.SERIES, List.of()),
				computed("totalEpisodes", "Total episodes", FieldType.NUMBER, AppliesTo.SERIES, List.of()),
				computed("watchthroughStatus", "Watchthrough status", FieldType.ENUM, AppliesTo.SERIES,
						enumNames(WatchthroughStatus.class)));
	}

	private static FieldMetadata referenceList(String key, String label, AppliesTo appliesTo, String path) {
		return new FieldMetadata(key, label, FieldType.REFERENCE_LIST, FieldType.REFERENCE_LIST,
				FieldKind.REFERENCE_LIST, appliesTo, true, false, false, null, null, List.of(), false, path);
	}

	private static FieldMetadata join(String key, String label, AppliesTo appliesTo, String path) {
		return new FieldMetadata(key, label, FieldType.MULTI, FieldType.MULTI, FieldKind.JOIN, appliesTo, true,
				false, false, null, null, List.of(), false, path);
	}

	private static FieldMetadata computed(String key, String label, FieldType valueType, AppliesTo appliesTo,
			List<String> enumValues) {
		return new FieldMetadata(key, label, FieldType.COMPUTED, valueType, FieldKind.COMPUTED, appliesTo, true, false,
				false, null, null, enumValues, false, null);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Reading the annotations
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * Reads every {@code @EntryField} of the class, in declaration order, and checks each annotation on its own. Only
	 * the declarations (annotation, Java type, modifiers) are read, never a value.
	 */
	static List<FieldMetadata> scan(Class<?> entityClass) {
		List<String> errors = new ArrayList<>();
		List<FieldMetadata> result = new ArrayList<>();
		for (Field field : entityClass.getDeclaredFields()) {
			EntryField a = field.getAnnotation(EntryField.class);
			if (a == null) {
				continue;
			}
			String where = entityClass.getSimpleName() + "." + field.getName() + " (key '" + a.key() + "')";
			Class<?> javaType = field.getType();
			if (a.key().isBlank()) {
				errors.add(where + ": key must not be empty");
			}
			if (Modifier.isStatic(field.getModifiers())) {
				errors.add(where + ": @EntryField must not be on a static field");
			}
			if (!a.type().isColumnType()) {
				errors.add(where + ": type " + a.type() + " cannot be declared with @EntryField; MULTI and COMPUTED"
						+ " fields are registered by hand in FieldMetadataService");
			}
			else if (!a.type().acceptsJavaType(javaType)) {
				errors.add(where + ": type " + a.type() + " does not fit the Java type " + javaType.getSimpleName());
			}
			if (javaType.isPrimitive() && !a.required()) {
				errors.add(where + ": a primitive field can never be null, so it must be required = true");
			}
			boolean hasBounds = a.min() != Long.MIN_VALUE || a.max() != Long.MAX_VALUE;
			if (hasBounds && !a.type().isNumeric()) {
				errors.add(where + ": min / max only apply to NUMBER and DURATION");
			}
			if (a.min() > a.max()) {
				errors.add(where + ": min is greater than max");
			}
			List<String> enumValues = javaType.isEnum() ? enumNames(javaType) : List.of();
			result.add(new FieldMetadata(a.key(), a.label(), a.type(), a.type(), FieldKind.COLUMN, a.appliesTo(),
					a.searchable(), a.required(), a.fullAccessOnly(), a.min() == Long.MIN_VALUE ? null : a.min(),
					a.max() == Long.MAX_VALUE ? null : a.max(), enumValues, a.needsInput(), field.getName()));
		}
		if (!errors.isEmpty()) {
			throw new FieldMappingException("Invalid @EntryField declarations:\n  - " + String.join("\n  - ", errors));
		}
		return result;
	}

	private static List<String> enumNames(Class<?> enumType) {
		return Arrays.stream(enumType.getEnumConstants()).map(c -> ((Enum<?>) c).name()).toList();
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Checks
	// ---------------------------------------------------------------------------------------------------------------

	/** Keys must be unique, so a field can't be declared twice. Throws {@link FieldMappingException} listing every clash. */
	static Map<String, FieldMetadata> index(List<FieldMetadata> declared) {
		List<String> errors = new ArrayList<>();
		Map<String, FieldMetadata> result = new LinkedHashMap<>();
		for (FieldMetadata f : declared) {
			if (result.put(f.key(), f) != null) {
				errors.add("'" + f.key() + "' is declared twice");
			}
		}
		if (!errors.isEmpty()) {
			throw new FieldMappingException("Entry fields in code are invalid:\n  - " + String.join("\n  - ", errors));
		}
		return result;
	}

}
