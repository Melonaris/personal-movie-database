package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SessionContext;
import com.pmdb.model.TmdbDiff;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.ComposerRef;
import com.pmdb.model.TmdbValues.FilmmakerRef;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.repository.GenreRepository;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * TMDB for the add flow and the comparison screen. TMDB never writes to an entry: everything here only reads, and
 * the user takes values over through the normal entry create or update.
 * <p>
 * Hidden genres: a TMDB genre whose local genre (matched by {@code tmdb_genre_id}) is hidden is left out for a normal
 * session, so the preview and the diff never show it. The same for the cast (step 13): an actor whose local actor
 * (matched by {@code tmdb_person_id}) is hidden is left out before the first 20 are taken.
 */
@Service
public class TmdbService {

	private final TmdbClient client;

	private final TmdbMapper mapper;

	private final TmdbTitles titles;

	private final GenreRepository genres;

	private final EntryService entries;

	private final CastService cast;

	public TmdbService(TmdbClient client, TmdbMapper mapper, TmdbTitles titles, GenreRepository genres,
			EntryService entries, CastService cast) {
		this.client = client;
		this.mapper = mapper;
		this.titles = titles;
		this.genres = genres;
		this.entries = entries;
		this.cast = cast;
	}

	/**
	 * TMDB search, first page. Needs a type and a non-blank query. The session picks the mode's cache and whether adult
	 * titles are included (full mode only, see {@link TmdbClient#search}).
	 */
	public List<TmdbSearchHit> search(SessionContext ctx, EntryType type, String query) {
		String q = query == null ? "" : query.strip();
		requireType(type);
		if (q.isEmpty()) {
			throw new FieldValidationException("query", "Search text is required");
		}
		return mapper.searchHits(type, client.search(ctx.fullAccess(), type, q));
	}

	/**
	 * The preview ("blueprint") of a new entry: TMDB's values mapped to the entry's fields, genres filtered for the
	 * session. Saves nothing. 404 if TMDB doesn't know the id, and in normal mode also if TMDB flags it adult (see
	 * {@link TmdbClient#movie}). {@link TmdbValues#adultOrSoftcore()} is what the full-mode preview pre-ticks
	 * "hidden" from; the controller's mapper gives it to full sessions only.
	 */
	@Transactional(readOnly = true)
	public TmdbValues preview(SessionContext ctx, EntryType type, Integer tmdbId) {
		requireType(type);
		if (tmdbId == null || tmdbId < 1) {
			throw new FieldValidationException("tmdbId", "TMDB id is required");
		}
		return forSession(ctx, titles.fetch(ctx, type, tmdbId));
	}

	/**
	 * The comparison screen ("refresh from TMDB") of an entry the session may see (404 otherwise): the fields where
	 * TMDB has a value that differs from the entry's, with both values. Fields TMDB doesn't provide are never listed
	 * (taking them over would only clear yours). Genres are compared as sets of names, seasons as a whole. Saves
	 * nothing; the user takes values over with a normal entry update.
	 */
	@Transactional(readOnly = true)
	public TmdbDiff diff(SessionContext ctx, UUID entryId) {
		EntryWithStates loaded = entries.get(ctx, entryId);
		Entry e = loaded.entry();
		if (e.getTmdbId() == null) {
			throw new FieldValidationException("tmdbId", "The entry has no TMDB id");
		}
		boolean series = e.getType() == EntryType.SERIES;
		// the entry's own values: TMDB's content flags don't apply (and the diff never shows them)
		TmdbValues current = new TmdbValues(e.getType(), e.getTmdbId(), e.getTitle(), e.getOriginalTitle(),
				e.getReleaseDate(), e.getDescription(), e.getPosterPath(), e.getRuntimeMinutes(), e.getSeriesStatus(),
				loaded.genres().stream().map(g -> new GenreRef(g.getTmdbGenreId(), g.getName())).toList(),
				series ? entries.seasons(ctx, entryId) : null, false, List.of(),
				e.getComposer() == null ? List.of()
						: List.of(new ComposerRef(e.getComposer().getTmdbPersonId(), e.getComposer().getName())),
				e.getTrailer(), series ? null : refs(e.getDirectors()), series ? refs(e.getCreators()) : null);
		// the entry exists; an id TMDB doesn't know (or an adult one in normal mode) is the entry's TMDB id's fault
		TmdbValues tmdb = forSession(ctx, titles.fetchForEntry(ctx, e.getType(), e.getTmdbId()));

		List<String> differing = FIELDS.stream()
			.filter(f -> f.appliesTo().appliesTo(e.getType()) && f.differs(current, tmdb))
			.map(TmdbField::key)
			.toList();
		Set<String> keys = Set.copyOf(differing);
		return new TmdbDiff(entryId, e.getTmdbId(), differing, current.only(keys), tmdb.only(keys),
				cast.withAttached(ctx, entryId, tmdb.cast()));
	}

	/**
	 * One field TMDB provides: its field key, its value in a {@link TmdbValues} (normalized for the comparison) and the
	 * entry types it applies to. It differs when TMDB has a value (not null, not an empty collection) that isn't the
	 * entry's.
	 */
	private record TmdbField(String key, Function<TmdbValues, Object> value, AppliesTo appliesTo,
			BiPredicate<TmdbValues, TmdbValues> rule) {

		TmdbField(String key, Function<TmdbValues, Object> value, AppliesTo appliesTo) {
			this(key, value, appliesTo, null);
		}

		boolean differs(TmdbValues current, TmdbValues tmdb) {
			if (rule != null) {
				return rule.test(current, tmdb);
			}
			Object theirs = value.apply(tmdb);
			boolean provided = theirs != null && !(theirs instanceof Collection<?> c && c.isEmpty());
			return provided && !Objects.equals(value.apply(current), theirs);
		}

	}

	/**
	 * Every field TMDB provides, in the order the diff lists them: the one place to add a TMDB field in this service
	 * ({@link TmdbValues#only} and the frontend's {@code utils/tmdb-values.ts} {@code TMDB_PROPERTY} follow it).
	 */
	private static final List<TmdbField> FIELDS = List.of(new TmdbField("title", TmdbValues::title, AppliesTo.ALL),
			new TmdbField("originalTitle", TmdbValues::originalTitle, AppliesTo.ALL),
			new TmdbField("releaseDate", TmdbValues::releaseDate, AppliesTo.ALL),
			new TmdbField("description", TmdbValues::description, AppliesTo.ALL),
			new TmdbField("posterPath", TmdbValues::posterPath, AppliesTo.ALL),
			new TmdbField("runtimeMinutes", TmdbValues::runtimeMinutes, AppliesTo.MOVIE),
			new TmdbField("seriesStatus", TmdbValues::seriesStatus, AppliesTo.SERIES),
			// genres as sets of names ignoring case
			new TmdbField("genre", TmdbService::nameSet, AppliesTo.ALL),
			// step 15: TMDB has composers and the entry's composer is none of them
			new TmdbField("composer", TmdbValues::composers, AppliesTo.ALL, TmdbService::composerDiffers),
			// step 20: TMDB has candidates and the entry's list is empty or names someone who is none of them
			new TmdbField("director", TmdbValues::directors, AppliesTo.MOVIE,
					(mine, theirs) -> filmmakersDiffer(mine.directors(), theirs.directors())),
			new TmdbField("creator", TmdbValues::creators, AppliesTo.SERIES,
					(mine, theirs) -> filmmakersDiffer(mine.creators(), theirs.creators())),
			// step 16: TMDB's trailer key; TMDB without one is no difference
			new TmdbField("trailer", TmdbValues::trailer, AppliesTo.ALL),
			// seasons as a whole, by season number
			new TmdbField("seasons", v -> TmdbValues.bySeasonNumber(v.seasons()), AppliesTo.SERIES));

	/**
	 * The composer differs when TMDB has candidates and the entry's composer is none of them: matched by TMDB person id,
	 * else (a composer without one) by name ignoring case. TMDB without a composer is never a difference: the entry's
	 * own composer stays (plan.md → Feature 6).
	 */
	private static boolean composerDiffers(TmdbValues current, TmdbValues tmdb) {
		if (tmdb.composers().isEmpty()) {
			return false;
		}
		return current.composers().stream().noneMatch(mine -> tmdb.composers().stream().anyMatch(theirs -> mine
			.tmdbPersonId() != null ? mine.tmdbPersonId().equals(theirs.tmdbPersonId())
					: mine.name().equalsIgnoreCase(theirs.name())));
	}

	/**
	 * A director or creator list differs (step 20) when TMDB has candidates and the entry's list is empty or names
	 * someone who is none of them: matched by TMDB person id, else (a name typed by hand) by name ignoring case. TMDB
	 * having nobody is never a difference (plan.md → Feature 11).
	 */
	private static boolean filmmakersDiffer(List<FilmmakerRef> mine, List<FilmmakerRef> theirs) {
		if (theirs.isEmpty()) {
			return false;
		}
		return mine.isEmpty() || mine.stream().anyMatch(m -> theirs.stream().noneMatch(t -> m.tmdbPersonId() != null
				? m.tmdbPersonId().equals(t.tmdbPersonId()) : m.name().equalsIgnoreCase(t.name())));
	}

	/** An entry's director or creator list as TMDB values (step 20), in order. */
	private static List<FilmmakerRef> refs(List<Filmmaker> list) {
		return list.stream().map(f -> new FilmmakerRef(f.getTmdbPersonId(), f.getName())).toList();
	}

	private static Set<String> nameSet(TmdbValues v) {
		return v.genres().stream().map(g -> g.name().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
	}

	/**
	 * Leaves out the genres the session must not see (normal mode: the hidden ones) and takes the cast the session may
	 * see: without hidden actors in normal mode, then the first 20 ({@link CastService#forSession}).
	 */
	TmdbValues forSession(SessionContext ctx, TmdbValues values) {
		Set<Integer> hidden = genres.tmdbGenreIdsHiddenFrom(ctx,
				values.genres().stream().map(GenreRef::tmdbGenreId).toList());
		TmdbValues withGenres = hidden.isEmpty() ? values
				: values.withGenres(values.genres().stream().filter(g -> !hidden.contains(g.tmdbGenreId())).toList());
		return withGenres.withCast(cast.forSession(ctx, values.cast()));
	}

	private static void requireType(EntryType type) {
		if (type == null) {
			throw new FieldValidationException("type", "Type is required");
		}
	}

}
