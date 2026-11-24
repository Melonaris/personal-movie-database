package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryInput;
import com.pmdb.model.FilmmakerPick;
import com.pmdb.model.SessionContext;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.model.enums.EntryType;
import com.pmdb.repository.FilmmakerRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A movie's directors and a series' creators (step 20, plan.md → Feature 11): suggestions, and linking names or TMDB
 * people to the one {@code filmmaker} row each names. Filmmakers have no hidden flag; in normal mode one that only
 * hidden or trashed entries name doesn't exist in the suggestions ({@code FilmmakerRepository.search}), but linking its
 * name (or TMDB person id) links that row and gives its existing spelling (names are unique ignoring case; residual
 * risk 6, like the composer).
 * <p>
 * Linking: a TMDB person by its TMDB person id, else by name ignoring case (that row gets the TMDB person id if it has
 * none), else a new filmmaker; a typed name by name ignoring case, else a new filmmaker. An existing filmmaker is never
 * renamed. Filmmakers are never deleted.
 */
@Service
@Transactional
public class FilmmakerService {

	/** The two REFERENCE_LIST fields: field key, request properties, the entry's list and TMDB's candidates. */
	enum ListField {

		DIRECTOR("director", "directors", "tmdbDirectorIds", "director", Entry::getDirectors, EntryInput::directors,
				EntryInput::tmdbDirectorIds, TmdbValues::directors),
		CREATOR("creator", "creators", "tmdbCreatorIds", "creator", Entry::getCreators, EntryInput::creators,
				EntryInput::tmdbCreatorIds, TmdbValues::creators);

		final String key;

		final String namesProperty;

		final String idsProperty;

		/** How TMDB's candidates are named in messages ("is not a director of this title on TMDB"). */
		final String noun;

		final Function<Entry, List<Filmmaker>> list;

		final Function<EntryInput, List<String>> names;

		final Function<EntryInput, List<Integer>> ids;

		final Function<TmdbValues, List<TmdbValues.FilmmakerRef>> candidates;

		ListField(String key, String namesProperty, String idsProperty, String noun,
				Function<Entry, List<Filmmaker>> list, Function<EntryInput, List<String>> names,
				Function<EntryInput, List<Integer>> ids,
				Function<TmdbValues, List<TmdbValues.FilmmakerRef>> candidates) {
			this.key = key;
			this.namesProperty = namesProperty;
			this.idsProperty = idsProperty;
			this.noun = noun;
			this.list = list;
			this.names = names;
			this.ids = ids;
			this.candidates = candidates;
		}

		static ListField of(String key) {
			return key.equals(DIRECTOR.key) ? DIRECTOR : CREATOR;
		}

	}

	/** At most this many names per list (after counting a name repeated ignoring case once). */
	public static final int MAX_NAMES = 20;

	private final FilmmakerRepository filmmakers;

	private final TmdbTitles titles;

	public FilmmakerService(FilmmakerRepository filmmakers, TmdbTitles titles) {
		this.filmmakers = filmmakers;
		this.titles = titles;
	}

	/** Filmmakers the session may see whose name contains {@code q}, by name. */
	@Transactional(readOnly = true)
	public List<Filmmaker> search(SessionContext ctx, String q, int limit) {
		return filmmakers.search(ctx, q, limit);
	}

	/**
	 * The name rules of a REFERENCE_LIST field (called by {@code FieldStateService.prepare}, errors keyed by the field
	 * key): never unknown; names or TMDB ids, not both; each name 1 to {@link Filmmaker#MAX_NAME} characters after
	 * trimming; at most {@link #MAX_NAMES} names (or ids), a name repeated ignoring case counted once.
	 */
	static void validate(String key, String label, EntryInput input, boolean unknown, Map<String, String> errors) {
		ListField field = ListField.of(key);
		List<String> names = field.names.apply(input);
		List<Integer> ids = field.ids.apply(input);
		if (unknown) {
			errors.put(key, label + " can't be unknown; leave it empty instead");
		}
		else if (names != null && !names.isEmpty() && ids != null) {
			errors.put(key, "send either " + field.namesProperty + " or " + field.idsProperty);
		}
		else if (names != null && names.stream().anyMatch(n -> n == null || n.isBlank())) {
			errors.put(key, label + " must be a list of names");
		}
		else if (names != null && names.stream().anyMatch(n -> n.strip().length() > Filmmaker.MAX_NAME)) {
			errors.put(key, label + " names must be at most " + Filmmaker.MAX_NAME + " characters");
		}
		else if (names != null && distinctNames(names).size() > MAX_NAMES) {
			errors.put(key, label + " must have at most " + MAX_NAMES + " names");
		}
		else if (ids != null && new LinkedHashSet<>(ids).size() > MAX_NAMES) {
			errors.put(field.idsProperty, "must have at most " + MAX_NAMES + " items");
		}
	}

	/** The names trimmed, in order, a name repeated ignoring case left out after its first time. */
	private static List<String> distinctNames(List<String> names) {
		Set<String> seen = new LinkedHashSet<>();
		List<String> result = new ArrayList<>();
		for (String n : names) {
			String name = n.strip();
			if (seen.add(name.toLowerCase(Locale.ROOT))) {
				result.add(name);
			}
		}
		return result;
	}

	/**
	 * What the input does to the entry's directors and creators, checked before anything is written (errors go into
	 * {@code errors}): for every list the input mentions (and the field rules accepted), the new list in order (empty
	 * clears it). TMDB ids are looked up among the candidates of the entry's TMDB title ({@code tmdbId}: the entry's
	 * TMDB id after the write). Writes nothing; it runs inside the entry's write (no transaction of its own).
	 */
	public Map<String, List<FilmmakerPick>> resolve(SessionContext ctx, EntryType type, Integer tmdbId,
			EntryInput input, Map<String, String> errors) {
		Map<String, List<FilmmakerPick>> result = new LinkedHashMap<>();
		for (ListField field : ListField.values()) {
			if (!input.present().contains(field.key) || errors.containsKey(field.key)
					|| errors.containsKey(field.idsProperty)) {
				continue;
			}
			List<Integer> ids = field.ids.apply(input);
			if (ids == null) {
				List<String> names = field.names.apply(input);
				result.put(field.key, names == null ? List.of()
						: distinctNames(names).stream().map(n -> new FilmmakerPick(n, null)).toList());
				continue;
			}
			if (ids.isEmpty()) {
				result.put(field.key, List.of());
				continue;
			}
			resolveTmdb(ctx, type, tmdbId, field, ids, errors).ifPresent(picks -> result.put(field.key, picks));
		}
		return result;
	}

	private Optional<List<FilmmakerPick>> resolveTmdb(SessionContext ctx, EntryType type, Integer tmdbId,
			ListField field, List<Integer> ids, Map<String, String> errors) {
		if (tmdbId == null || type == null) {
			errors.put(field.idsProperty, "needs the entry's TMDB id");
			return Optional.empty();
		}
		List<TmdbValues.FilmmakerRef> candidates;
		try {
			candidates = field.candidates.apply(titles.fetchForEntry(ctx, type, tmdbId));
		}
		catch (FieldValidationException unknownToTmdb) {
			errors.putAll(unknownToTmdb.errors());
			return Optional.empty();
		}
		List<FilmmakerPick> picks = new ArrayList<>();
		for (Integer id : new LinkedHashSet<>(ids)) {
			Optional<TmdbValues.FilmmakerRef> candidate = candidates.stream()
				.filter(c -> id.equals(c.tmdbPersonId()))
				.findFirst();
			if (candidate.isEmpty()) {
				errors.put(field.idsProperty, "is not a " + field.noun + " of this title on TMDB");
				return Optional.empty();
			}
			picks.add(new FilmmakerPick(candidate.get().name(), candidate.get().tmdbPersonId()));
		}
		return Optional.of(picks);
	}

	/**
	 * Replaces the entry's lists as resolved by {@link #resolve} (linking or creating each filmmaker). Two names that
	 * link the same row count once. An unchanged list is left alone; a changed one is emptied and flushed first, so the
	 * new rows never collide with the old ones on the primary key while positions move.
	 */
	public void apply(SessionContext ctx, Entry entry, Map<String, List<FilmmakerPick>> picks) {
		picks.forEach((key, list) -> {
			Map<UUID, Filmmaker> linked = new LinkedHashMap<>();
			for (FilmmakerPick pick : list) {
				Filmmaker f = link(ctx, pick.name(), pick.tmdbPersonId());
				linked.putIfAbsent(f.getId(), f);
			}
			List<Filmmaker> current = ListField.of(key).list.apply(entry);
			List<Filmmaker> wanted = List.copyOf(linked.values());
			if (current.stream().map(Filmmaker::getId).toList().equals(List.copyOf(linked.keySet()))) {
				return;
			}
			if (!current.isEmpty()) {
				current.clear();
				filmmakers.flush();
			}
			current.addAll(wanted);
		});
	}

	/**
	 * The one filmmaker row of a name (and TMDB person id, if given), created when there is none. Also for the import.
	 * {@code name} is trimmed and at most {@link Filmmaker#MAX_NAME} characters (checked by the callers).
	 */
	Filmmaker link(SessionContext ctx, String name, Integer tmdbPersonId) {
		if (tmdbPersonId != null) {
			Optional<Filmmaker> byTmdb = filmmakers.findForLinking(ctx, tmdbPersonId);
			if (byTmdb.isPresent()) {
				return byTmdb.get();
			}
		}
		Optional<Filmmaker> byName = filmmakers.findForLinking(ctx, name);
		if (byName.isPresent()) {
			Filmmaker existing = byName.get();
			if (tmdbPersonId != null && existing.getTmdbPersonId() == null) {
				existing.setTmdbPersonId(tmdbPersonId);
			}
			return existing;
		}
		// insert unless another save created it in the meantime (never a unique violation), then read the one row
		filmmakers.createIfAbsent(ctx, name, tmdbPersonId);
		return (tmdbPersonId == null ? Optional.<Filmmaker>empty() : filmmakers.findForLinking(ctx, tmdbPersonId))
			.or(() -> filmmakers.findForLinking(ctx, name))
			.orElseThrow();
	}

}
