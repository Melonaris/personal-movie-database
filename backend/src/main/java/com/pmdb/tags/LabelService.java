package com.pmdb.tags;

import com.pmdb.entry.EntryDtos.FullLabel;
import com.pmdb.entry.EntryDtos.Label;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import com.pmdb.repository.GenreRepository;
import com.pmdb.repository.TagRepository;
import com.pmdb.security.SessionContext;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tag and genre lists (autocomplete) and, in full mode only, their {@code hidden} flag. Hiding a label hides only the
 * label, never the entries carrying it.
 */
@Service
@Transactional
public class LabelService {

	public enum Kind {
		TAG, GENRE
	}

	private final TagRepository tags;

	private final GenreRepository genres;

	public LabelService(TagRepository tags, GenreRepository genres) {
		this.tags = tags;
		this.genres = genres;
	}

	/** Labels for autocomplete and filters: in normal mode only visible ones used by visible entries. */
	@Transactional(readOnly = true)
	public List<?> list(SessionContext ctx, Kind kind, String q, int limit) {
		if (kind == Kind.TAG) {
			return tags.search(ctx, q, limit).stream().map(t -> view(ctx, t.getId(), t.getName(), t.isHidden())).toList();
		}
		return genres.search(ctx, q, limit).stream().map(g -> view(ctx, g.getId(), g.getName(), g.isHidden())).toList();
	}

	/** One label; 404 if the session can't see it. */
	@Transactional(readOnly = true)
	public Object get(SessionContext ctx, Kind kind, UUID id) {
		if (kind == Kind.TAG) {
			Tag t = tags.find(ctx, id).orElseThrow(NotFoundException::new);
			return view(ctx, t.getId(), t.getName(), t.isHidden());
		}
		Genre g = genres.find(ctx, id).orElseThrow(NotFoundException::new);
		return view(ctx, g.getId(), g.getName(), g.isHidden());
	}

	/**
	 * Full mode: sets a label's hidden flag. Tags are unique on (name, hidden): if a tag with the same name already
	 * has the target flag, the two are merged (its entries are relinked to that tag and this one is deleted), and the
	 * merged tag is returned.
	 */
	public FullLabel setHidden(SessionContext ctx, Kind kind, UUID id, boolean hidden) {
		if (!ctx.fullAccess()) {
			throw new IllegalStateException("full access only");
		}
		if (kind == Kind.GENRE) {
			Genre g = genres.find(ctx, id).orElseThrow(NotFoundException::new);
			g.setHidden(hidden);
			return new FullLabel(g.getId(), g.getName(), g.isHidden());
		}
		Tag tag = tags.find(ctx, id).orElseThrow(NotFoundException::new);
		if (tag.isHidden() == hidden) {
			return new FullLabel(tag.getId(), tag.getName(), tag.isHidden());
		}
		Tag twin = tags.findNamed(ctx, tag.getName(), hidden).orElse(null);
		if (twin == null) {
			tag.setHidden(hidden);
			return new FullLabel(tag.getId(), tag.getName(), tag.isHidden());
		}
		tags.merge(ctx, tag, twin);
		return new FullLabel(twin.getId(), twin.getName(), twin.isHidden());
	}

	private static Object view(SessionContext ctx, UUID id, String name, boolean hidden) {
		return ctx.fullAccess() ? new FullLabel(id, name, hidden) : new Label(id, name);
	}

}
