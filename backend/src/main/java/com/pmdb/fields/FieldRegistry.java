package com.pmdb.fields;

import com.pmdb.exception.FieldMappingException;
import com.pmdb.fields.RegisteredField.Kind;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.FieldDefinition;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.model.field.EntryField;
import com.pmdb.model.field.FieldType;
import com.pmdb.repository.FieldDefinitionRepository;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The list of all entry fields: the {@code @EntryField} columns of {@link Entry} (found by reflection), plus the
 * join fields (tags, genres) and the read-only computed fields, which are registered by hand below.
 * <p>
 * <b>Startup check:</b> the stored fields in code must match the {@code field_definition} rows exactly (same keys,
 * same appliesTo), otherwise the app refuses to start. That catches a forgotten migration INSERT or a forgotten
 * annotation immediately.
 * <p>
 * Fields marked {@code fullAccessOnly} (the {@code hidden} flag) only exist in full mode: the
 * {@code fullAccess=false} lookups behave exactly as if the field did not exist.
 */
@Component
public class FieldRegistry {

	private final Map<String, RegisteredField> fields;

	@Autowired
	public FieldRegistry(FieldDefinitionRepository definitions) {
		this(Entry.class, definitions.findAll());
	}

	/** Scans {@code entityClass} and checks it against {@code definitions}. Throws {@link FieldMappingException}. */
	FieldRegistry(Class<?> entityClass, Collection<FieldDefinition> definitions) {
		List<RegisteredField> declared = new ArrayList<>(scan(entityClass));
		declared.addAll(handRegistered());
		this.fields = check(declared, definitions);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Lookups
	// ---------------------------------------------------------------------------------------------------------------

	/** All fields of the given mode, in display order. */
	public List<RegisteredField> fields(boolean fullAccess) {
		return fields.values().stream().filter(f -> fullAccess || !f.fullAccessOnly()).toList();
	}

	/** Fields of the given mode that apply to an entry type. */
	public List<RegisteredField> fieldsFor(EntryType type, boolean fullAccess) {
		return fields(fullAccess).stream().filter(f -> f.appliesTo().appliesTo(type)).toList();
	}

	/** A field of the given mode. In normal mode, a full-access-only key is reported exactly like a key that does not exist. */
	public Optional<RegisteredField> find(String key, boolean fullAccess) {
		RegisteredField f = fields.get(key);
		if (f == null || (f.fullAccessOnly() && !fullAccess)) {
			return Optional.empty();
		}
		return Optional.of(f);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Hand-registered fields
	// ---------------------------------------------------------------------------------------------------------------

	/** Join fields and computed fields. They have no column on {@code entry}, so there is no annotation to scan. */
	static List<RegisteredField> handRegistered() {
		return List.of(
				join("genre", "Genres", "genres.name"),
				join("tag", "Tags", "tags.name"),
				computed("lastWatched", "Last watched", FieldType.DATE, AppliesTo.MOVIE, List.of()),
				computed("seasonCount", "Seasons", FieldType.NUMBER, AppliesTo.SERIES, List.of()),
				computed("totalEpisodes", "Total episodes", FieldType.NUMBER, AppliesTo.SERIES, List.of()),
				computed("watchthroughStatus", "Watchthrough status", FieldType.ENUM, AppliesTo.SERIES,
						enumNames(WatchthroughStatus.class)));
	}

	private static RegisteredField join(String key, String label, String path) {
		return new RegisteredField(key, label, FieldType.MULTI, FieldType.MULTI, Kind.JOIN, AppliesTo.ALL, true,
				false, false, null, null, List.of(), false, path, null);
	}

	private static RegisteredField computed(String key, String label, FieldType valueType, AppliesTo appliesTo,
			List<String> enumValues) {
		return new RegisteredField(key, label, FieldType.COMPUTED, valueType, Kind.COMPUTED, appliesTo, true, false,
				false, null, null, enumValues, false, null, null);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Scanning
	// ---------------------------------------------------------------------------------------------------------------

	/** Reads every {@code @EntryField} of the class, in declaration order, and checks each annotation on its own. */
	static List<RegisteredField> scan(Class<?> entityClass) {
		List<String> errors = new ArrayList<>();
		List<RegisteredField> result = new ArrayList<>();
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
						+ " fields are registered by hand in FieldRegistry");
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
			field.setAccessible(true);
			List<String> enumValues = javaType.isEnum() ? enumNames(javaType) : List.of();
			result.add(new RegisteredField(a.key(), a.label(), a.type(), a.type(), Kind.COLUMN, a.appliesTo(),
					a.searchable(), a.required(), a.fullAccessOnly(), a.min() == Long.MIN_VALUE ? null : a.min(),
					a.max() == Long.MAX_VALUE ? null : a.max(), enumValues, false, field.getName(), field));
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
	// Startup check
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * Compares the fields in code with the {@code field_definition} rows and returns the registry map with
	 * {@code needsInput} taken from the rows. Throws {@link FieldMappingException} listing every mismatch.
	 */
	static Map<String, RegisteredField> check(List<RegisteredField> declared, Collection<FieldDefinition> definitions) {
		List<String> errors = new ArrayList<>();
		Map<String, FieldDefinition> rows = definitions.stream()
				.collect(Collectors.toMap(FieldDefinition::getFieldKey, Function.identity()));
		Map<String, RegisteredField> result = new LinkedHashMap<>();
		for (RegisteredField f : declared) {
			if (result.containsKey(f.key())) {
				errors.add("'" + f.key() + "' is declared twice");
				continue;
			}
			FieldDefinition row = rows.get(f.key());
			if (!f.stored()) {
				if (row != null) {
					errors.add("'" + f.key() + "' is a computed field but has a field_definition row;"
							+ " computed fields hold no value of their own and must not have one");
				}
				result.put(f.key(), f);
				continue;
			}
			if (row == null) {
				errors.add("'" + f.key() + "' is declared in code but has no field_definition row"
						+ " (forgot the INSERT in the migration?)");
				continue;
			}
			if (row.getAppliesTo() != f.appliesTo()) {
				errors.add("'" + f.key() + "' applies to " + f.appliesTo() + " in code but to " + row.getAppliesTo()
						+ " in field_definition");
			}
			result.put(f.key(), f.withNeedsInput(row.isNeedsInput()));
		}
		TreeSet<String> onlyInDb = new TreeSet<>(rows.keySet());
		declared.forEach(f -> onlyInDb.remove(f.key()));
		for (String key : onlyInDb) {
			errors.add("'" + key + "' has a field_definition row but no field in code"
					+ " (forgot the @EntryField annotation, or the migration that removes the row?)");
		}
		if (!errors.isEmpty()) {
			throw new FieldMappingException("Entry fields in code do not match the field_definition table:\n  - "
					+ String.join("\n  - ", errors));
		}
		return result;
	}

}
