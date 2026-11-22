package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.ComposerPick;
import com.pmdb.model.EntryInput;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Composer;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntryType;
import com.pmdb.repository.ComposerRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The composer of an entry (step 15, plan.md → Feature 6): suggestions, and linking a name or a TMDB composer to the one
 * composer row it names. Composers have no hidden flag; in normal mode a composer only hidden or trashed entries name
 * doesn't exist in the suggestions ({@code ComposerRepository.search}), but linking its name (or TMDB person id) links
 * that row and gives its existing spelling (names are unique ignoring case; residual risk 6).
 * <p>
 * Linking: a TMDB composer by its TMDB person id, else by name ignoring case (that row gets the TMDB person id if it has
 * none), else a new composer; a typed name by name ignoring case, else a new composer. An existing composer is never
 * renamed. Composers are never deleted.
 */
@Service
@Transactional
public class ComposerService {

	private final ComposerRepository composers;

	private final TmdbTitles titles;

	public ComposerService(ComposerRepository composers, TmdbTitles titles) {
		this.composers = composers;
		this.titles = titles;
	}

	/** Composers the session may see whose name contains {@code q}, by name. */
	@Transactional(readOnly = true)
	public List<Composer> search(SessionContext ctx, String q, int limit) {
		return composers.search(ctx, q, limit);
	}

	/**
	 * What the input does to the entry's composer, checked before anything is written (errors go into {@code errors}):
	 * empty when the input doesn't mention {@code composer}. {@code tmdbComposerId} is looked up among the composers of
	 * the entry's TMDB title ({@code tmdbId}: the entry's TMDB id after the write); the name rules (length, not both)
	 * are {@code FieldStateService}'s. Writes nothing; it runs inside the entry's write (no transaction of its own).
	 */
	public Optional<ComposerPick> resolve(SessionContext ctx, EntryType type, Integer tmdbId, EntryInput input,
			Map<String, String> errors) {
		if (!input.present().contains("composer") || errors.containsKey("composer")) {
			return Optional.empty();
		}
		if (input.tmdbComposerId() == null) {
			String name = input.composer() == null ? null : input.composer().strip();
			return Optional.of(name == null || name.isEmpty() ? ComposerPick.CLEAR : new ComposerPick(name, null));
		}
		if (tmdbId == null || type == null) {
			errors.put("tmdbComposerId", "needs the entry's TMDB id");
			return Optional.empty();
		}
		try {
			return titles.fetchForEntry(ctx, type, tmdbId)
				.composers()
				.stream()
				.filter(c -> input.tmdbComposerId().equals(c.tmdbPersonId()))
				.findFirst()
				.map(c -> new ComposerPick(c.name(), c.tmdbPersonId()))
				.or(() -> {
					errors.put("tmdbComposerId", "is not a composer of this title on TMDB");
					return Optional.empty();
				});
		}
		catch (FieldValidationException unknownToTmdb) {
			errors.putAll(unknownToTmdb.errors());
			return Optional.empty();
		}
	}

	/** Sets the entry's composer as resolved by {@link #resolve} (linking or creating it), or clears it. */
	public void apply(SessionContext ctx, Entry entry, ComposerPick pick) {
		entry.setComposer(pick.clears() ? null : link(ctx, pick.name(), pick.tmdbPersonId()));
	}

	/**
	 * The one composer row of a name (and TMDB person id, if given), created when there is none. Also for the import.
	 * {@code name} is trimmed and at most {@link Composer#MAX_NAME} characters (checked by the callers).
	 */
	Composer link(SessionContext ctx, String name, Integer tmdbPersonId) {
		if (tmdbPersonId != null) {
			Optional<Composer> byTmdb = composers.findForLinking(ctx, tmdbPersonId);
			if (byTmdb.isPresent()) {
				return byTmdb.get();
			}
		}
		Optional<Composer> byName = composers.findForLinking(ctx, name);
		if (byName.isPresent()) {
			Composer existing = byName.get();
			if (tmdbPersonId != null && existing.getTmdbPersonId() == null) {
				existing.setTmdbPersonId(tmdbPersonId);
			}
			return existing;
		}
		// insert unless another save created it in the meantime (never a unique violation), then read the one row
		composers.createIfAbsent(ctx, name, tmdbPersonId);
		return (tmdbPersonId == null ? Optional.<Composer>empty() : composers.findForLinking(ctx, tmdbPersonId))
			.or(() -> composers.findForLinking(ctx, name))
			.orElseThrow();
	}

}
