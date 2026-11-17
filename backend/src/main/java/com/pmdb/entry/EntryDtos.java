package com.pmdb.entry;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.fields.FieldValue;
import com.pmdb.model.enums.EntryType;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The request and response shapes of entries. <b>Normal mode and full mode use separate types</b>: the normal ones
 * have no {@code hidden} property at all (not a null one), so nothing in a normal-mode response can hint that hidden
 * data exists, and a {@code hidden} value a normal session sends is dropped like any unknown property.
 */
public final class EntryDtos {

	private EntryDtos() {
	}

	/** Either response shape. */
	public sealed interface EntryView permits NormalEntry, FullEntry {

		UUID id();

	}

	/** A tag or genre label in normal mode. */
	public record Label(UUID id, String name) {
	}

	/** A tag or genre label in full mode, with its own hidden flag. */
	public record FullLabel(UUID id, String name, boolean hidden) {
	}

	/**
	 * An entry in normal mode.
	 *
	 * @param fields every field that applies to the entry's type, as {@code {state, value}}, including the read-only
	 * computed ones
	 * @param deletedAt only set for entries in the trash
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record NormalEntry(UUID id, EntryType type, String title, Map<String, FieldValue> fields,
			List<Label> tags, List<Label> genres, Instant createdAt, Instant updatedAt,
			Instant deletedAt) implements EntryView {
	}

	/** An entry in full mode: like {@link NormalEntry} plus {@code hidden}, with full labels. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record FullEntry(UUID id, EntryType type, String title, boolean hidden, Map<String, FieldValue> fields,
			List<FullLabel> tags, List<FullLabel> genres, Instant createdAt, Instant updatedAt,
			Instant deletedAt) implements EntryView {
	}

	/** A create or update in either mode, after parsing: {@code hidden} is null unless a full session set it. */
	public record EntryWrite(Map<String, FieldValue> fields, Boolean hidden) {

		public EntryWrite {
			fields = fields == null ? Map.of() : fields;
		}

	}

	/** Create / update body in normal mode. Has no {@code hidden}: a sent one is ignored like any unknown property. */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record NormalEntryRequest(Map<String, FieldValue> fields) {

		EntryWrite toWrite() {
			return new EntryWrite(fields, null);
		}

	}

	/** Create / update body in full mode. {@code hidden} null = leave as is (or false on create). */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record FullEntryRequest(Map<String, FieldValue> fields, Boolean hidden) {

		EntryWrite toWrite() {
			return new EntryWrite(fields, hidden);
		}

	}

	/** One page of a list, with the total count (hidden entries are never counted in normal mode). */
	public record Page<T>(List<T> items, long total, int page, int size) {
	}

}
