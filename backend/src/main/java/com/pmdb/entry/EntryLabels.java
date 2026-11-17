package com.pmdb.entry;

import com.pmdb.auth.SessionContext;
import com.pmdb.fields.FieldValue;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.field.FieldState;
import com.pmdb.tags.LabelRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Writes the {@code tag} and {@code genre} fields of an entry: a KNOWN list of names replaces the labels, MISSING (or
 * an empty list) removes them. Tags and genres can't be unknown.
 * <ul>
 * <li><b>Normal mode</b> only changes the entry's visible labels. Hidden labels stay linked, untouched, exactly like
 * the entry's {@code hidden} column. A name is linked to the visible label of that name; if there is none, a new
 * visible label is created, even if a hidden one has that name (tags are unique on (name, hidden), so this never
 * conflicts and never reveals the hidden one).</li>
 * <li><b>Full mode</b> sees and sets all labels. A name keeps the label the entry already has with that name;
 * otherwise it takes the visible label, then the hidden one, then creates a visible one.</li>
 * </ul>
 */
@Component
public class EntryLabels {

	@PersistenceContext
	private EntityManager em;

	private final LabelRepository labels;

	public EntryLabels(LabelRepository labels) {
		this.labels = labels;
	}

	/** A validated change, applied only when the whole write is valid. */
	public interface Prepared {

		void applyTo(Entry entry);

	}

	/** Validates the tag / genre inputs; errors are added to {@code errors}, nothing changes yet. */
	public Prepared prepare(SessionContext ctx, Entry entry, Map<String, FieldValue> inputs,
			Map<String, String> errors) {
		List<Prepared> changes = new ArrayList<>();
		inputs.forEach((key, input) -> {
			String label = key.equals("tag") ? "Tags" : "Genres";
			if (input == null || input.state() == null) {
				errors.put(key, "a state (KNOWN, UNKNOWN or MISSING) is required");
				return;
			}
			if (input.state() == FieldState.UNKNOWN) {
				errors.put(key, label + " can't be unknown; leave them empty instead");
				return;
			}
			Set<String> names = new LinkedHashSet<>();
			if (input.state() == FieldState.KNOWN && input.value() != null) {
				if (!(input.value() instanceof List<?> list)) {
					errors.put(key, label + " must be a list of names");
					return;
				}
				for (Object o : list) {
					if (!(o instanceof String s) || s.isBlank()) {
						errors.put(key, label + " must be a list of names");
						return;
					}
					names.add(s.strip());
				}
			}
			changes.add(switch (key) {
				case "tag" -> e -> setTags(ctx, e, names);
				case "genre" -> e -> setGenres(ctx, e, names);
				default -> throw new IllegalStateException("No writer for join field " + key);
			});
		});
		return e -> changes.forEach(c -> c.applyTo(e));
	}

	private void setTags(SessionContext ctx, Entry entry, Set<String> names) {
		Set<Tag> current = entry.getTags();
		Set<Tag> result = new LinkedHashSet<>();
		if (!ctx.fullAccess()) {
			current.stream().filter(Tag::isHidden).forEach(result::add); // hidden links stay untouched
		}
		for (String name : names) {
			Tag tag = current.stream()
				.filter(t -> t.getName().equals(name) && (ctx.fullAccess() || !t.isHidden()))
				.findFirst()
				.or(() -> labels.visibleTagNamed(name))
				.or(() -> ctx.fullAccess() ? labels.hiddenTagNamed(ctx, name) : java.util.Optional.empty())
				.orElseGet(() -> persist(new Tag(name, false)));
			result.add(tag);
		}
		current.retainAll(result);
		current.addAll(result);
		entry.touch();
	}

	private void setGenres(SessionContext ctx, Entry entry, Set<String> names) {
		Set<Genre> current = entry.getGenres();
		Set<Genre> result = new LinkedHashSet<>();
		if (!ctx.fullAccess()) {
			current.stream().filter(Genre::isHidden).forEach(result::add); // hidden links stay untouched
		}
		for (String name : names) {
			Genre genre = current.stream()
				.filter(g -> g.getName().equals(name) && (ctx.fullAccess() || !g.isHidden()))
				.findFirst()
				.or(() -> labels.visibleGenreNamed(name))
				.or(() -> ctx.fullAccess() ? labels.hiddenGenreNamed(ctx, name) : java.util.Optional.empty())
				.orElseGet(() -> persist(new Genre(null, name)));
			result.add(genre);
		}
		current.retainAll(result);
		current.addAll(result);
		entry.touch();
	}

	private <T> T persist(T label) {
		em.persist(label);
		return label;
	}

}
