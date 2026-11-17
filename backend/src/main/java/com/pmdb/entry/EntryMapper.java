package com.pmdb.entry;

import com.pmdb.entry.EntryDtos.EntryView;
import com.pmdb.entry.EntryDtos.FullEntry;
import com.pmdb.entry.EntryDtos.FullLabel;
import com.pmdb.entry.EntryDtos.Label;
import com.pmdb.entry.EntryDtos.NormalEntry;
import com.pmdb.fields.FieldRegistry;
import com.pmdb.fields.FieldStateService;
import com.pmdb.fields.FieldValue;
import com.pmdb.fields.RegisteredField;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import com.pmdb.security.SessionContext;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Turns entries into the response DTO of the session's mode. Normal mode gets {@link NormalEntry} (no {@code hidden}
 * property, hidden tags and genres left out); full mode gets {@link FullEntry}. These are separate types, not one type
 * with a nullable property.
 */
@Component
public class EntryMapper {

	private final FieldRegistry registry;

	private final FieldStateService fieldStates;

	private final ComputedFields computed;

	public EntryMapper(FieldRegistry registry, FieldStateService fieldStates, ComputedFields computed) {
		this.registry = registry;
		this.fieldStates = fieldStates;
		this.computed = computed;
	}

	public EntryView toView(SessionContext ctx, Entry entry) {
		return toViews(ctx, List.of(entry)).getFirst();
	}

	/** Maps a batch; computed fields are loaded with one query each for the whole batch. */
	public List<EntryView> toViews(SessionContext ctx, List<Entry> entries) {
		Map<UUID, Map<String, FieldValue>> computedValues = computed.load(ctx, entries.stream().map(Entry::getId).toList());
		return entries.stream().map(e -> map(ctx, e, computedValues.getOrDefault(e.getId(), Map.of()))).toList();
	}

	private EntryView map(SessionContext ctx, Entry e, Map<String, FieldValue> computedValues) {
		boolean full = ctx.fullAccess();
		Map<String, FieldValue> fields = new LinkedHashMap<>();
		for (RegisteredField f : registry.fieldsFor(e.getType(), full)) {
			fields.put(f.key(), f.stored() ? fieldStates.read(e, f, full)
					: computedValues.getOrDefault(f.key(), FieldValue.MISSING));
		}
		if (full) {
			return new FullEntry(e.getId(), e.getType(), e.getTitle(), e.isHidden(), fields,
					labels(e.getTags().stream(), t -> new FullLabel(t.getId(), t.getName(), t.isHidden()), FullLabel::name),
					labels(e.getGenres().stream(), g -> new FullLabel(g.getId(), g.getName(), g.isHidden()),
							FullLabel::name),
					e.getCreatedAt(), e.getUpdatedAt(), e.getDeletedAt());
		}
		return new NormalEntry(e.getId(), e.getType(), e.getTitle(), fields,
				labels(e.getTags().stream().filter(t -> !t.isHidden()), (Tag t) -> new Label(t.getId(), t.getName()),
						Label::name),
				labels(e.getGenres().stream().filter(g -> !g.isHidden()),
						(Genre g) -> new Label(g.getId(), g.getName()), Label::name),
				e.getCreatedAt(), e.getUpdatedAt(), e.getDeletedAt());
	}

	private static <S, T> List<T> labels(Stream<S> source, Function<S, T> map, Function<T, String> name) {
		return source.map(map).sorted(Comparator.comparing(name, String.CASE_INSENSITIVE_ORDER)).toList();
	}

}
