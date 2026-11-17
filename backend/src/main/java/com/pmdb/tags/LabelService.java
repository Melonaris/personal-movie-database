package com.pmdb.tags;

import com.pmdb.api.NotFoundException;
import com.pmdb.auth.SessionContext;
import com.pmdb.entry.EntryDtos.FullLabel;
import com.pmdb.entry.EntryDtos.Label;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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

	@PersistenceContext
	private EntityManager em;

	private final LabelRepository labels;

	public LabelService(LabelRepository labels) {
		this.labels = labels;
	}

	/** Labels for autocomplete and filters: in normal mode only visible ones used by visible entries. */
	@Transactional(readOnly = true)
	public List<?> list(SessionContext ctx, Kind kind, String q, int limit) {
		if (kind == Kind.TAG) {
			return labels.tags(ctx, q, limit).stream().map(t -> view(ctx, t.getId(), t.getName(), t.isHidden())).toList();
		}
		return labels.genres(ctx, q, limit).stream().map(g -> view(ctx, g.getId(), g.getName(), g.isHidden())).toList();
	}

	/** One label; 404 if the session can't see it. */
	@Transactional(readOnly = true)
	public Object get(SessionContext ctx, Kind kind, UUID id) {
		if (kind == Kind.TAG) {
			Tag t = labels.tag(ctx, id).orElseThrow(NotFoundException::new);
			return view(ctx, t.getId(), t.getName(), t.isHidden());
		}
		Genre g = labels.genre(ctx, id).orElseThrow(NotFoundException::new);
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
			Genre g = labels.genre(ctx, id).orElseThrow(NotFoundException::new);
			g.setHidden(hidden);
			return new FullLabel(g.getId(), g.getName(), g.isHidden());
		}
		Tag tag = labels.tag(ctx, id).orElseThrow(NotFoundException::new);
		if (tag.isHidden() == hidden) {
			return new FullLabel(tag.getId(), tag.getName(), tag.isHidden());
		}
		Tag twin = hidden ? labels.hiddenTagNamed(ctx, tag.getName()).orElse(null)
				: labels.visibleTagNamed(tag.getName()).orElse(null);
		if (twin == null) {
			tag.setHidden(hidden);
			return new FullLabel(tag.getId(), tag.getName(), tag.isHidden());
		}
		em.flush();
		em.createNativeQuery("insert into entry_tag (entry_id, tag_id) select entry_id, :target from entry_tag"
				+ " where tag_id = :source on conflict do nothing")
			.setParameter("target", twin.getId())
			.setParameter("source", tag.getId())
			.executeUpdate();
		em.createNativeQuery("delete from tag where id = :source").setParameter("source", tag.getId()).executeUpdate();
		em.clear();
		return new FullLabel(twin.getId(), twin.getName(), twin.isHidden());
	}

	private static Object view(SessionContext ctx, UUID id, String name, boolean hidden) {
		return ctx.fullAccess() ? new FullLabel(id, name, hidden) : new Label(id, name);
	}

}
