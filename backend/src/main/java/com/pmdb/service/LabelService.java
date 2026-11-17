package com.pmdb.service;

import com.pmdb.exception.NotFoundException;
import com.pmdb.model.EntryInput;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Label;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.enums.LabelKind;
import com.pmdb.repository.GenreRepository;
import com.pmdb.repository.TagRepository;
import com.pmdb.security.SessionContext;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tags and genres: lists for autocomplete, the {@code hidden} flag (full mode only), and the hidden-link rules for an
 * entry's labels. Hiding a label hides only the label, never the entries carrying it.
 * <ul>
 * <li><b>Normal mode</b> only sees and changes an entry's visible labels. Hidden labels stay linked, untouched,
 * exactly like the entry's {@code hidden} column. A name is linked to the visible label of that name; if there is
 * none, a new visible label is created, even if a hidden one has that name (tags are unique on (name, hidden), so
 * this never conflicts and never reveals the hidden one).</li>
 * <li><b>Full mode</b> sees and sets all labels. A name keeps the label the entry already has with that name;
 * otherwise it takes the visible label, then the hidden one, then creates a visible one.</li>
 * </ul>
 */
@Service
@Transactional
public class LabelService {

	private static final Comparator<Label> BY_NAME = Comparator.comparing(Label::getName,
			String.CASE_INSENSITIVE_ORDER);

	private final TagRepository tags;

	private final GenreRepository genres;

	public LabelService(TagRepository tags, GenreRepository genres) {
		this.tags = tags;
		this.genres = genres;
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Lists and the hidden flag
	// -----------------------------------------------------------------------------------------------------------------

	/** Labels for autocomplete and filters: in normal mode only visible ones used by visible entries. */
	@Transactional(readOnly = true)
	public List<? extends Label> search(SessionContext ctx, LabelKind kind, String q, int limit) {
		return kind == LabelKind.TAG ? tags.search(ctx, q, limit) : genres.search(ctx, q, limit);
	}

	/** One label; 404 if the session can't see it. */
	@Transactional(readOnly = true)
	public Label get(SessionContext ctx, LabelKind kind, UUID id) {
		return find(ctx, kind, id);
	}

	/**
	 * Sets a label's hidden flag, in full mode only: for a normal session (or {@code hidden == null}) nothing changes
	 * and the label is returned as it is (404 if the session can't see it).
	 * <p>
	 * Tags are unique on (name, hidden): if a tag with the same name already has the target flag, the two are merged
	 * (its entries are relinked to that tag and this one is deleted), and the merged tag is returned.
	 */
	public Label update(SessionContext ctx, LabelKind kind, UUID id, Boolean hidden) {
		Label label = find(ctx, kind, id);
		if (!ctx.fullAccess() || hidden == null || label.isHidden() == hidden) {
			return label;
		}
		if (label instanceof Genre g) {
			g.setHidden(hidden);
			return g;
		}
		Tag tag = (Tag) label;
		Tag twin = tags.findNamed(ctx, tag.getName(), hidden).orElse(null);
		if (twin == null) {
			tag.setHidden(hidden);
			return tag;
		}
		tags.merge(ctx, tag, twin);
		return twin;
	}

	private Label find(SessionContext ctx, LabelKind kind, UUID id) {
		return (kind == LabelKind.TAG ? tags.find(ctx, id).map(Label.class::cast) : genres.find(ctx, id))
			.orElseThrow(NotFoundException::new);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// An entry's labels
	// -----------------------------------------------------------------------------------------------------------------

	/** The entry's tags the session may see, sorted by name. */
	public List<Tag> visibleTags(SessionContext ctx, Entry entry) {
		return entry.getTags().stream().filter(t -> ctx.fullAccess() || !t.isHidden()).sorted(BY_NAME).toList();
	}

	/** The entry's genres the session may see, sorted by name. */
	public List<Genre> visibleGenres(SessionContext ctx, Entry entry) {
		return entry.getGenres().stream().filter(g -> ctx.fullAccess() || !g.isHidden()).sorted(BY_NAME).toList();
	}

	/**
	 * Applies the {@code tag} / {@code genre} part of a validated write: a present list replaces the labels the
	 * session may see (null or empty removes them); absent ones stay as they are.
	 */
	public void apply(SessionContext ctx, Entry entry, EntryInput input) {
		if (input.present().contains("tag")) {
			setTags(ctx, entry, names(input.tags()));
		}
		if (input.present().contains("genre")) {
			setGenres(ctx, entry, names(input.genres()));
		}
	}

	private static Set<String> names(List<String> raw) {
		Set<String> names = new LinkedHashSet<>();
		if (raw != null) {
			raw.forEach(n -> names.add(n.strip()));
		}
		return names;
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
				.or(() -> tags.findNamed(ctx, name, false))
				.or(() -> tags.findNamed(ctx, name, true))
				.orElseGet(() -> tags.save(new Tag(name, false)));
			result.add(tag);
		}
		current.retainAll(result);
		current.addAll(result);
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
				.or(() -> genres.findNamed(ctx, name, false))
				.or(() -> genres.findNamed(ctx, name, true))
				.orElseGet(() -> genres.save(new Genre(null, name)));
			result.add(genre);
		}
		current.retainAll(result);
		current.addAll(result);
	}

}
