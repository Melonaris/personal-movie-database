package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SessionContext;
import com.pmdb.model.SimilarMedia;
import com.pmdb.model.TmdbDiff;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.tmdb.TmdbSearchPage;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.CompanyRef;
import com.pmdb.model.TmdbValues.ComposerRef;
import com.pmdb.model.TmdbValues.FilmmakerRef;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.TmdbValues.KeywordRef;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.entity.CompanyLabel;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.GenreRepository;
import com.pmdb.repository.NetworkRepository;
import com.pmdb.repository.StudioRepository;
import com.pmdb.repository.spec.EntrySorts;
import com.pmdb.repository.spec.EntrySpecs;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * TMDB for the add flow and the comparison screen. TMDB never writes to an entry: everything here only reads, and
 * the user takes values over through the normal entry create or update.
 * <p>
 * Hidden genres: a TMDB genre whose local genre (matched by {@code tmdb_genre_id}) is hidden is left out for a normal
 * session, so the preview and the diff never show it. The same for the cast (step 13): an actor whose local actor
 * (matched by {@code tmdb_person_id}) is hidden is left out before the first 20 are taken. And for studios and
 * networks (step 21): one whose local label (matched by its TMDB id) is hidden is left out, like a genre.
 * <p>
 * Keywords (step 34) are not filtered by hidden tags: they are linked by name, and normal mode never links a hidden
 * tag by name, so leaving one out would be the only thing that told a normal session about it.
 */
@Service
public class TmdbService {

	/** The Similar tab shows at most this many of TMDB's recommendations (step 33). */
	public static final int SIMILAR_MEDIA_LIMIT = 20;

	private final TmdbClient client;

	private final TmdbMapper mapper;

	private final TmdbTitles titles;

	private final GenreRepository genres;

	private final StudioRepository studios;

	private final NetworkRepository networks;

	private final EntryService entries;

	private final CastService cast;

	private final EntryRepository entryRepository;

	public TmdbService(TmdbClient client, TmdbMapper mapper, TmdbTitles titles, GenreRepository genres,
			StudioRepository studios, NetworkRepository networks, EntryService entries, CastService cast,
			EntryRepository entryRepository) {
		this.client = client;
		this.mapper = mapper;
		this.titles = titles;
		this.genres = genres;
		this.studios = studios;
		this.networks = networks;
		this.entries = entries;
		this.cast = cast;
		this.entryRepository = entryRepository;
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
				e.getTrailer(), series ? null : refs(e.getDirectors()), series ? refs(e.getCreators()) : null,
				companyRefs(loaded.studios()), series ? companyRefs(loaded.networks()) : null, List.of());
		// the entry exists; an id TMDB doesn't know (or an adult one in normal mode) is the entry's TMDB id's fault
		TmdbValues tmdb = forSession(ctx, titles.fetchForEntry(ctx, e.getType(), e.getTmdbId()));

		List<String> differing = FIELDS.stream()
			.filter(f -> f.appliesTo().appliesTo(e.getType()) && f.differs(current, tmdb))
			.map(TmdbField::key)
			.toList();
		Set<String> keys = Set.copyOf(differing);
		return new TmdbDiff(entryId, e.getTmdbId(), differing, current.only(keys), tmdb.only(keys),
				cast.withAttached(ctx, entryId, tmdb.cast()), notCarried(tmdb.keywords(), loaded.tags()));
	}

	/**
	 * Step 34: TMDB's keywords without those the entry already carries as a tag the session sees (by name, ignoring
	 * case), so the comparison screen only offers what a save adds. {@code tags} are already the session's (in normal
	 * mode never a hidden one), so a keyword that only matches a hidden tag stays offered: nothing reveals the hidden tag.
	 */
	private static List<KeywordRef> notCarried(List<KeywordRef> keywords, List<Tag> tags) {
		Set<String> carried = tags.stream().map(t -> t.getName().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
		return keywords.stream().filter(k -> !carried.contains(k.name().toLowerCase(Locale.ROOT))).toList();
	}

	/**
	 * The entry page's Similar tab (step 33, plan.md → Feature 24): the titles TMDB recommends for the TMDB title of an
	 * entry the session may see (else the bare 404, like any unknown id), in TMDB's order, without the entry's own TMDB
	 * id, at most {@link #SIMILAR_MEDIA_LIMIT}. Each carries the library entry with its TMDB id and type, found in one
	 * session-filtered query (in normal mode never a hidden entry, so its recommendation has none); of several, the
	 * first by title. No TMDB id, or an id TMDB doesn't know: none. No key or a TMDB outage: the 503 of every TMDB call.
	 */
	@Transactional(readOnly = true)
	public List<SimilarMedia> similarMedia(SessionContext ctx, UUID entryId) {
		Entry e = entryRepository.findLive(ctx, entryId).orElseThrow(NotFoundException::new);
		Integer own = e.getTmdbId();
		if (own == null) {
			return List.of();
		}
		TmdbSearchPage page;
		try {
			page = client.recommendations(ctx.fullAccess(), e.getType(), own);
		}
		catch (NotFoundException unknown) {
			// the entry's TMDB id is unknown to TMDB (or an adult title's, which normal mode never reads): nothing to show
			return List.of();
		}
		// TMDB's order; a title TMDB lists twice once (the frontend tracks the cards by TMDB id)
		Set<Integer> seen = new HashSet<>();
		List<TmdbSearchHit> hits = mapper.searchHits(e.getType(), page)
			.stream()
			.filter(h -> h.tmdbId() != own && seen.add(h.tmdbId()))
			.limit(SIMILAR_MEDIA_LIMIT)
			.toList();
		if (hits.isEmpty()) {
			return List.of();
		}
		Map<Integer, UUID> inLibrary = new HashMap<>();
		Specification<Entry> sameIds = Specification.where(EntrySpecs.ofType(e.getType()))
			.and(EntrySpecs.hasTmdbIdIn(hits.stream().map(TmdbSearchHit::tmdbId).toList()));
		for (Entry match : entryRepository.findAllLive(ctx, sameIds, EntrySorts.BY_TITLE)) {
			inLibrary.putIfAbsent(match.getTmdbId(), match.getId());
		}
		return hits.stream()
			.map(h -> new SimilarMedia(h.tmdbId(), h.type(), h.title(), h.releaseDate(), h.posterPath(),
					inLibrary.get(h.tmdbId())))
			.toList();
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
			// step 21: like the directors: TMDB has candidates and the entry's list is empty or has one that is none
			new TmdbField("studio", TmdbValues::studios, AppliesTo.ALL,
					(mine, theirs) -> companiesDiffer(mine.studios(), theirs.studios())),
			new TmdbField("network", TmdbValues::networks, AppliesTo.SERIES,
					(mine, theirs) -> companiesDiffer(mine.networks(), theirs.networks())),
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

	/**
	 * A studio or network list differs (step 21) when TMDB has candidates and the entry's visible list is empty or has a
	 * label that is none of them: matched by TMDB id, else (a name typed by hand) by name ignoring case. TMDB having none
	 * is never a difference (plan.md → Feature 12).
	 */
	private static boolean companiesDiffer(List<CompanyRef> mine, List<CompanyRef> theirs) {
		if (theirs.isEmpty()) {
			return false;
		}
		return mine.isEmpty() || mine.stream().anyMatch(m -> theirs.stream().noneMatch(t -> m.tmdbId() != null
				? m.tmdbId().equals(t.tmdbId()) : m.name().equalsIgnoreCase(t.name())));
	}

	/** An entry's studios or networks the session may see as TMDB values (step 21), by name. */
	private static List<CompanyRef> companyRefs(List<? extends CompanyLabel> labels) {
		return labels.stream().map(l -> new CompanyRef(l.getTmdbId(), l.getName())).toList();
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
		// step 21: the studios and networks whose label is hidden, like genres
		TmdbValues withCompanies = withGenres.withCompanies(
				visibleCompanies(values.studiosIfCarried(), ids -> studios.tmdbIdsHiddenFrom(ctx, ids)),
				visibleCompanies(values.networksIfCarried(), ids -> networks.tmdbIdsHiddenFrom(ctx, ids)));
		return withCompanies.withCast(cast.forSession(ctx, values.cast()));
	}

	/** TMDB's studios or networks without those {@code hiddenFrom} names (null stays null: not carried). */
	private static List<CompanyRef> visibleCompanies(List<CompanyRef> list,
			Function<List<Integer>, Set<Integer>> hiddenFrom) {
		if (list == null || list.isEmpty()) {
			return list;
		}
		Set<Integer> hidden = hiddenFrom.apply(list.stream().map(CompanyRef::tmdbId).toList());
		return hidden.isEmpty() ? list : list.stream().filter(c -> !hidden.contains(c.tmdbId())).toList();
	}

	private static void requireType(EntryType type) {
		if (type == null) {
			throw new FieldValidationException("type", "Type is required");
		}
	}

}
