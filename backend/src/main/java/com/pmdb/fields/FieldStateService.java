package com.pmdb.fields;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.fields.RegisteredField.Kind;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.field.FieldState;
import com.pmdb.model.field.FieldType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;

/**
 * Combines column values and unknown markers into field states, and keeps them consistent on writes:
 * <ul>
 * <li>setting a value deletes the marker</li>
 * <li>marking unknown sets the column to null and inserts the marker</li>
 * <li>clearing a value (without unknown) makes it MISSING again</li>
 * </ul>
 * The service changes the managed {@link Entry} in memory; the caller's transaction writes column and markers
 * together.
 * <p>
 * Tags and genres (JOIN fields) are read here, but written by {@code EntryLabels}, which has to keep hidden links
 * (EntryService routes them there). Computed fields come from their own queries and are never read or written here.
 * <p>
 * {@code fullAccess=false} means normal mode: full-access-only fields (the {@code hidden} flag) behave as if they
 * didn't exist, and hidden tags and genres are left out.
 */
@Service
public class FieldStateService {

	private final FieldRegistry registry;

	public FieldStateService(FieldRegistry registry) {
		this.registry = registry;
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Reading
	// ---------------------------------------------------------------------------------------------------------------

	/** The state and value of every stored field that applies to the entry's type, in registry order. */
	public Map<String, FieldValue> readAll(Entry entry, boolean fullAccess) {
		Entry e = unproxy(entry);
		Map<String, FieldValue> result = new LinkedHashMap<>();
		for (RegisteredField f : registry.fieldsFor(e.getType(), fullAccess)) {
			if (f.stored()) {
				result.put(f.key(), read(e, f, fullAccess));
			}
		}
		return result;
	}

	/** The state and value of one stored field. */
	public FieldValue read(Entry entry, RegisteredField field, boolean fullAccess) {
		Entry e = unproxy(entry);
		return switch (field.kind()) {
			case COMPUTED -> throw new IllegalArgumentException(field.key() + " is computed and has no state");
			case JOIN -> {
				List<String> names = joinValues(e, field, fullAccess);
				yield names.isEmpty() ? FieldValue.MISSING : FieldValue.known(names);
			}
			case COLUMN -> {
				Object value = field.get(e);
				if (value != null) {
					yield FieldValue.known(value);
				}
				yield e.getUnknownFields().contains(field.key()) ? FieldValue.UNKNOWN : FieldValue.MISSING;
			}
		};
	}

	public FieldState state(Entry entry, RegisteredField field, boolean fullAccess) {
		return read(entry, field, fullAccess).state();
	}

	/**
	 * Fields that apply to the entry, have {@code needs_input} and are MISSING. For an existing entry these are its
	 * open task; a new entry must have none before it can be saved.
	 */
	public List<RegisteredField> missingInput(Entry entry, boolean fullAccess) {
		Entry e = unproxy(entry);
		return registry.fieldsFor(e.getType(), fullAccess).stream()
				.filter(f -> f.stored() && f.needsInput())
				.filter(f -> read(e, f, fullAccess).state() == FieldState.MISSING)
				.toList();
	}

	private static List<String> joinValues(Entry e, RegisteredField field, boolean fullAccess) {
		Stream<String> names = switch (field.key()) {
			case "tag" -> e.getTags().stream().filter(t -> fullAccess || !t.isHidden()).map(Tag::getName);
			case "genre" -> e.getGenres().stream().filter(g -> fullAccess || !g.isHidden()).map(Genre::getName);
			default -> throw new IllegalStateException("No reader for join field " + field.key());
		};
		return names.sorted(String.CASE_INSENSITIVE_ORDER).toList();
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Writing
	// ---------------------------------------------------------------------------------------------------------------

	/** Applies one field. See {@link #applyAll}. */
	public void apply(Entry entry, String key, FieldValue input, boolean fullAccess) {
		applyAll(entry, java.util.Collections.singletonMap(key, input), fullAccess);
	}

	/**
	 * Validates every input first and changes nothing if any is invalid; then applies all of them. Each input is a
	 * value (KNOWN), UNKNOWN or a clear (MISSING, or KNOWN with a null / blank value).
	 *
	 * @throws FieldValidationException listing every rejected field
	 */
	public void applyAll(Entry entry, Map<String, FieldValue> inputs, boolean fullAccess) {
		Entry e = unproxy(entry);
		Map<String, String> errors = new LinkedHashMap<>();
		List<Runnable> changes = new ArrayList<>();
		inputs.forEach((key, input) -> {
			try {
				changes.add(prepare(e, key, input, fullAccess));
			}
			catch (FieldValidationException ex) {
				errors.putAll(ex.errors());
			}
		});
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		changes.forEach(Runnable::run);
		if (!changes.isEmpty()) {
			e.touch();
		}
	}

	/** Validates one input and returns the change to make. */
	private Runnable prepare(Entry e, String key, FieldValue input, boolean fullAccess) {
		RegisteredField f = registry.find(key, fullAccess)
				.orElseThrow(() -> new FieldValidationException(key, "unknown field"));
		if (f.readOnly()) {
			throw new FieldValidationException(key, f.label() + " is read-only");
		}
		if (!f.appliesTo().appliesTo(e.getType())) {
			throw new FieldValidationException(key, f.label() + " does not apply to " + e.getType());
		}
		if (f.kind() == Kind.JOIN) {
			// tags and genres need the hidden-link rules of EntryLabels
			throw new UnsupportedOperationException(key + " is written by EntryLabels, not FieldStateService");
		}
		if (input == null || input.state() == null) {
			throw new FieldValidationException(key, "a state (KNOWN, UNKNOWN or MISSING) is required");
		}
		FieldState target = input.state();
		Object value = null;
		if (target == FieldState.KNOWN) {
			value = convert(f, input.value());
			if (value == null) {
				target = FieldState.MISSING; // a null or blank value clears the field
			}
		}
		if (f.required() && target != FieldState.KNOWN) {
			throw new FieldValidationException(key, f.label() + " is required");
		}
		if (f.key().equals("type") && e.getId() != null && value != e.getType()) {
			throw new FieldValidationException(key, "the type of an existing entry cannot be changed");
		}
		Object newValue = value;
		return switch (target) {
			case KNOWN -> () -> {
				f.set(e, newValue);
				e.removeUnknownMarker(f.key());
			};
			case UNKNOWN -> () -> {
				f.set(e, null);
				e.addUnknownMarker(f.key());
			};
			case MISSING -> () -> {
				f.set(e, null);
				e.removeUnknownMarker(f.key());
			};
		};
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Conversion and validation
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * Converts a JSON value (String, Number, Boolean, ...) to the field's Java type and checks the field's rules
	 * (min / max, allowed enum values). Returns null for null or blank input.
	 *
	 * @throws FieldValidationException if the value doesn't fit the field
	 */
	public Object convert(RegisteredField f, Object raw) {
		if (raw == null || (raw instanceof String s && s.isBlank())) {
			return null;
		}
		FieldType type = f.valueType();
		return switch (type) {
			case TEXT -> requireString(f, raw).strip();
			case LONG_TEXT -> requireString(f, raw);
			case NUMBER, DURATION -> checkBounds(f, toInteger(f, raw));
			case DATE -> toDate(f, raw);
			case ENUM -> toEnum(f, raw);
			case BOOLEAN -> {
				if (raw instanceof Boolean b) {
					yield b;
				}
				throw invalid(f, "must be true or false");
			}
			case MULTI, COMPUTED -> throw new IllegalArgumentException("No single value conversion for " + type);
		};
	}

	private static String requireString(RegisteredField f, Object raw) {
		if (raw instanceof String s) {
			return s;
		}
		throw invalid(f, "must be text");
	}

	private static Integer toInteger(RegisteredField f, Object raw) {
		try {
			BigDecimal number = switch (raw) {
				case Integer i -> BigDecimal.valueOf(i);
				case Long l -> BigDecimal.valueOf(l);
				case Short s -> BigDecimal.valueOf(s);
				case BigInteger b -> new BigDecimal(b);
				case BigDecimal b -> b;
				case Double d -> BigDecimal.valueOf(d);
				case Float fl -> BigDecimal.valueOf(fl);
				case String s -> new BigDecimal(s.strip());
				default -> throw invalid(f, "must be a whole number");
			};
			return number.intValueExact();
		}
		catch (NumberFormatException | ArithmeticException e) {
			throw invalid(f, "must be a whole number");
		}
	}

	private static Integer checkBounds(RegisteredField f, Integer value) {
		if (f.min() != null && value < f.min()) {
			throw invalid(f, "must be at least " + f.min());
		}
		if (f.max() != null && value > f.max()) {
			throw invalid(f, "must be at most " + f.max());
		}
		return value;
	}

	private static LocalDate toDate(RegisteredField f, Object raw) {
		if (raw instanceof LocalDate d) {
			return d;
		}
		if (raw instanceof String s) {
			try {
				return LocalDate.parse(s.strip());
			}
			catch (DateTimeParseException e) {
				// fall through
			}
		}
		throw invalid(f, "must be a date (YYYY-MM-DD)");
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static Object toEnum(RegisteredField f, Object raw) {
		String name = raw instanceof Enum<?> en ? en.name() : raw instanceof String s ? s.strip() : null;
		if (name == null || !f.enumValues().contains(name)) {
			throw invalid(f, "must be one of " + String.join(", ", f.enumValues()));
		}
		if (f.javaField() != null) {
			return Enum.valueOf((Class<? extends Enum>) f.javaField().getType(), name);
		}
		return name; // computed enum: the name is the value
	}

	private static FieldValidationException invalid(RegisteredField f, String message) {
		return new FieldValidationException(f.key(), f.label() + " " + message);
	}

	private static Entry unproxy(Entry entry) {
		return (Entry) Hibernate.unproxy(Objects.requireNonNull(entry));
	}

}
