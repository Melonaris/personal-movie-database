package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.ComposerPick;
import com.pmdb.model.ComputedValues;
import com.pmdb.model.EntryInput;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.FilmmakerPick;
import com.pmdb.model.RankingScores;
import com.pmdb.model.ResolvedRole;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.VisibleLabels;
import com.pmdb.model.SimilarEntry;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.FieldState;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.WatchEventRepository;
import com.pmdb.repository.WatchthroughRepository;
import com.pmdb.repository.spec.EntrySorts;
import com.pmdb.repository.spec.EntrySpecs;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.PredicateSpecification;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entry create, read, update and list. Every write goes through {@link FieldStateService} (column fields) and
 * {@link LabelService} (tags and genres), {@link ComposerService} (the composer) and {@link FilmmakerService}
 * (directors and creators, step 20), so field states stay consistent. In normal mode {@code hidden} is never
 * read, written or mentioned; hidden entries are reported as not found.
 */
@Service
@Transactional
public class EntryService {

	/** At most this many title matches in the duplicate check. */
	private static final int SIMILAR_LIMIT = 10;

	private final EntryRepository entries;

	private final FieldStateService fieldStates;

	private final LabelService labels;

	private final ComputedValuesService computedValues;

	private final SeriesSeasonRepository seasons;

	private final CastService cast;

	private final ComposerService composers;

	private final FilmmakerService filmmakers;

	private final WatchthroughRepository watchthroughs;

	private final WatchEventRepository watchEvents;

	private final RankingService ranking;

	private final CollectionService collections;

	public EntryService(EntryRepository entries, FieldStateService fieldStates, LabelService labels,
			ComputedValuesService computedValues, SeriesSeasonRepository seasons, CastService cast,
			ComposerService composers, FilmmakerService filmmakers, WatchthroughRepository watchthroughs,
			WatchEventRepository watchEvents, RankingService ranking, CollectionService collections) {
		this.ranking = ranking;
		this.collections = collections;
		this.watchEvents = watchEvents;
		this.composers = composers;
		this.filmmakers = filmmakers;
		this.watchthroughs = watchthroughs;
		this.entries = entries;
		this.fieldStates = fieldStates;
		this.labels = labels;
		this.computedValues = computedValues;
		this.seasons = seasons;
		this.cast = cast;
	}

	@Transactional(readOnly = true)
	public EntryWithStates get(SessionContext ctx, UUID id) {
		return withStates(ctx, load(ctx, id));
	}

	/** One page of the list. In normal mode hidden entries are neither listed nor counted. */
	@Transactional(readOnly = true)
	public Page<EntryWithStates> list(SessionContext ctx, EntryListQuery query) {
		Specification<Entry> filter = Specification.where(EntrySpecs.ofType(query.type()))
			.and(EntrySpecs.quickFilter(query.filter()))
			// the "only hidden / only visible" filter exists in full mode only
			.and(ctx.fullAccess() ? EntrySpecs.hiddenIs(query.hidden()) : PredicateSpecification.unrestricted());
		Page<Entry> page = entries.findLive(ctx, filter,
				PageRequest.of(query.page(), query.size(), EntrySorts.of(query.sort())));
		return withStates(ctx, page);
	}

	/**
	 * One page of a collection's entries (step 28, plan.md → Feature 20, "Endpoints"): its live direct members the
	 * session sees, movies or series only with {@code type}, by title ignoring case, then id; 25 per page by default, 1
	 * to 200. A collection that doesn't exist for the session is a bare 404.
	 */
	@Transactional(readOnly = true)
	public Page<EntryWithStates> listInCollection(SessionContext ctx, UUID collectionId, EntryType type, int page,
			int size) {
		collections.requireExisting(ctx, collectionId);
		Specification<Entry> filter = Specification.where(EntrySpecs.ofType(type))
			.and(EntrySpecs.inCollection(collectionId));
		Page<Entry> found = entries.findLive(ctx, filter, PageRequest.of(Math.max(0, page),
				Math.clamp(size, 1, EntryListQuery.MAX_SIZE), EntrySorts.BY_TITLE));
		return withStates(ctx, found);
	}

	/**
	 * The duplicate check of the add flow: entries with the same TMDB id (of that type) first, then entries whose title
	 * or original title is similar to {@code title} ({@code pg_trgm}), best match first. Only entries the session may
	 * see are considered (in normal mode never a hidden one), and trashed entries never. A warning for the user, never
	 * a block: creating a duplicate always works.
	 */
	@Transactional(readOnly = true)
	public List<SimilarEntry> similar(SessionContext ctx, String title, EntryType type, Integer tmdbId) {
		String t = title == null ? "" : title.strip();
		if (t.isEmpty() && tmdbId == null) {
			throw new FieldValidationException("title", "Title or TMDB id is required");
		}
		if (tmdbId != null && type == null) {
			throw new FieldValidationException("type", "Type is required with a TMDB id");
		}
		Map<UUID, SimilarEntry> result = new LinkedHashMap<>();
		if (tmdbId != null) {
			Specification<Entry> sameTmdbId = Specification.where(EntrySpecs.ofType(type))
				.and(EntrySpecs.hasTmdbId(tmdbId));
			for (Entry e : entries.findAllLive(ctx, sameTmdbId, EntrySorts.BY_TITLE)) {
				result.put(e.getId(), new SimilarEntry(e.getId(), e.getType(), e.getTitle(), e.getOriginalTitle(),
						e.getReleaseDate(), e.getPosterPath(), e.getStatus(), false, e.isHidden(), true, 1.0));
			}
		}
		if (!t.isEmpty()) {
			for (EntryRepository.SimilarTitle row : entries.findSimilarTitles(ctx, t,
					type == null ? null : type.name(), SIMILAR_LIMIT)) {
				result.putIfAbsent(row.getId(), new SimilarEntry(row.getId(), EntryType.valueOf(row.getType()),
						row.getTitle(), row.getOriginalTitle(), row.getReleaseDate(), row.getPosterPath(),
						row.getStatus() == null ? null : EntryStatus.valueOf(row.getStatus()), false, row.getHidden(),
						false, row.getScore()));
			}
		}
		// watching: an IN_PROGRESS watchthrough, read through the entry like every watch row (entryVisibleTo)
		Set<UUID> watching = watchthroughs.statuses(ctx, result.keySet())
			.stream()
			.filter(r -> r.status() == WatchthroughStatus.IN_PROGRESS)
			.map(WatchthroughRepository.StatusRow::entryId)
			.collect(Collectors.toSet());
		return result.values().stream().map(s -> s.withWatching(watching.contains(s.id()))).toList();
	}

	/**
	 * Creates an entry. {@code type} and {@code title} are required, and every applicable field that needs input must
	 * be given a value or be marked unknown, so a new entry starts without a task. {@code hidden} is only taken from a
	 * full session; a normal-mode entry is always visible. {@code removeCast} has nothing to remove on a new entry and
	 * is ignored.
	 */
	public EntryWithStates create(SessionContext ctx, EntryInput input) {
		return create(ctx, input, null);
	}

	/**
	 * Creates an entry like {@link #create(SessionContext, EntryInput)}; with {@code lastWatchedOn} (the add flow's
	 * Watched, which needs the status WATCHED in the input) it also logs that day in the same transaction: one watch
	 * event for a movie, one FINISHED watchthrough ending that day (no start date, no progress) for a series.
	 */
	public EntryWithStates create(SessionContext ctx, EntryInput input, LocalDate lastWatchedOn) {
		return create(ctx, input, lastWatchedOn, List.of());
	}

	/**
	 * Creates an entry like {@link #create(SessionContext, EntryInput, LocalDate)} and puts it into the collections
	 * {@code collectionIds} (step 28, plan.md → Feature 20; create only, at most 20) in the same transaction: an id the
	 * session can't use is 400 {@code collectionIds[n]} "is not a collection" with the other field errors, and nothing
	 * is written; an entry created hidden only goes into hidden collections ({@code collectionIds[n]} "is not hidden, so
	 * it can't hold a hidden entry").
	 */
	public EntryWithStates create(SessionContext ctx, EntryInput input, LocalDate lastWatchedOn,
			List<UUID> collectionIds) {
		boolean full = ctx.fullAccess();
		if (input.type() == null) {
			throw new FieldValidationException("type", "Type is required");
		}
		Entry entry = new Entry(input.type(), null);
		Map<String, String> errors = new LinkedHashMap<>();
		if (lastWatchedOn != null && input.status() != EntryStatus.WATCHED) {
			errors.put("lastWatchedOn", "only goes with the status Watched");
		}
		Runnable columns = fieldStates.prepare(entry, input, full, true, errors);
		validateSeasons(entry, input, errors);
		LabelService.validateAddTags(input, errors);
		// the picked roles, resolved against the TMDB title of the request (writes nothing)
		List<ResolvedRole> roles = cast.resolve(ctx, input.type(), input.tmdbId(), input.addCast(), errors);
		Optional<ComposerPick> composer = composers.resolve(ctx, input.type(), input.tmdbId(), input, errors);
		Map<String, List<FilmmakerPick>> lists = filmmakers.resolve(ctx, input.type(), input.tmdbId(), input, errors);
		List<EntryCollection> into = collections.resolveForNewEntry(ctx, collectionIds,
				full && Boolean.TRUE.equals(input.hidden()), errors);
		if (errors.isEmpty()) {
			columns.run();
			labels.apply(ctx, entry, input);
			composer.ifPresent(pick -> composers.apply(ctx, entry, pick));
			filmmakers.apply(ctx, entry, lists);
			Map<String, FieldState> states = fieldStates.states(entry, labels.visible(ctx, entry),
					ComputedValues.NONE, full);
			for (FieldMetadata f : fieldStates.missingInput(entry.getType(), states, full)) {
				errors.put(f.key(), f.label() + " needs a value or must be marked unknown");
			}
		}
		if (!errors.isEmpty()) {
			// rolls back anything already written (e.g. a new tag)
			throw new FieldValidationException(errors);
		}
		entry.setHidden(full && Boolean.TRUE.equals(input.hidden()));
		entries.save(entry);
		applySeasons(ctx, entry, input);
		cast.attach(ctx, entry, roles);
		collections.addNewEntry(ctx, entry, into);
		if (lastWatchedOn != null) {
			logLastWatched(entry, lastWatchedOn);
		}
		return withStates(ctx, entry);
	}

	/** The new entry's one viewing: a watch event (movie) or a FINISHED watchthrough ending that day (series). */
	private void logLastWatched(Entry entry, LocalDate day) {
		if (entry.getType() == EntryType.MOVIE) {
			watchEvents.save(new WatchEvent(entry, day, null));
			return;
		}
		Watchthrough w = new Watchthrough(entry, null);
		w.setStatus(WatchthroughStatus.FINISHED);
		w.setFinishedOn(day);
		watchthroughs.save(w);
	}

	/**
	 * Changes the fields the input mentions; all others stay as they are. A MISSING result is allowed (it is an open
	 * task). {@code hidden} only changes for a full session; hiding an entry that is in collections that are not hidden
	 * is refused (409, {@code HideConflictException}; step 28, plan.md → Feature 20, "Hiding an entry that is in
	 * collections"), see {@link #update(SessionContext, UUID, EntryInput, boolean)}.
	 */
	public EntryWithStates update(SessionContext ctx, UUID id, EntryInput input) {
		return update(ctx, id, input, false);
	}

	/**
	 * {@link #update(SessionContext, UUID, EntryInput)}; with {@code forceHidden} a full-mode hide of an entry that is
	 * in collections that are not hidden first takes it out of them (the collections it leaves empty are deleted,
	 * upward) instead of being refused, in the same transaction. A normal session can't hide, so {@code forceHidden}
	 * changes nothing for it.
	 */
	public EntryWithStates update(SessionContext ctx, UUID id, EntryInput input, boolean forceHidden) {
		Entry entry = load(ctx, id);
		Map<String, String> errors = new LinkedHashMap<>();
		Runnable columns = fieldStates.prepare(entry, input, ctx.fullAccess(), false, errors);
		validateSeasons(entry, input, errors);
		LabelService.validateAddTags(input, errors);
		// the picked roles, resolved against the entry's TMDB title as it will be after this update (writes nothing)
		Integer tmdbId = input.mentions("tmdbId") ? input.tmdbId() : entry.getTmdbId();
		List<ResolvedRole> roles = cast.resolve(ctx, entry.getType(), tmdbId, input.addCast(), errors);
		Optional<ComposerPick> composer = composers.resolve(ctx, entry.getType(), tmdbId, input, errors);
		Map<String, List<FilmmakerPick>> lists = filmmakers.resolve(ctx, entry.getType(), tmdbId, input, errors);
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		if (ctx.fullAccess() && Boolean.TRUE.equals(input.hidden()) && !entry.isHidden()) {
			// hidden content only goes into hidden collections: refused (409) or, forced, taken out of the others first
			collections.beforeHiding(ctx, entry, forceHidden);
		}
		columns.run();
		labels.apply(ctx, entry, input);
		composer.ifPresent(pick -> composers.apply(ctx, entry, pick));
		filmmakers.apply(ctx, entry, lists);
		applySeasons(ctx, entry, input);
		// the comparison screen's unticked attached roles go first, so the same save can tick another one
		cast.detach(ctx, entry, input.removeCast());
		cast.attach(ctx, entry, roles);
		if (ctx.fullAccess() && input.hidden() != null) {
			entry.setHidden(input.hidden());
		}
		if (input.mentionsAnything() || !input.addCast().isEmpty() || !input.removeCast().isEmpty()
				|| !input.addTags().isEmpty() || (ctx.fullAccess() && input.hidden() != null)) {
			entry.touch(); // also when only a marker, a label link or a role changed
		}
		return withStates(ctx, entry);
	}

	/** The season rules ({@link SeasonRules#validate}) for the seasons the input mentions. */
	private static void validateSeasons(Entry entry, EntryInput input, Map<String, String> errors) {
		if (input.present().contains(EntryInput.SEASONS)) {
			SeasonRules.validate(entry.getType(), input.seasons(), errors);
		}
	}

	/** A present {@code seasons} list replaces all seasons of the series (null or empty removes them). */
	private void applySeasons(SessionContext ctx, Entry entry, EntryInput input) {
		if (!input.present().contains(EntryInput.SEASONS) || entry.getType() != EntryType.SERIES) {
			return;
		}
		List<SeasonInfo> list = input.seasons() == null ? List.of() : input.seasons();
		seasons.replace(ctx, entry.getId(), list.stream()
			.map(s -> new SeriesSeason(entry.getId(), s.seasonNumber(), s.episodeCount()))
			.toList());
	}

	/** The seasons of a series the session may see, by season number. */
	@Transactional(readOnly = true)
	public List<SeasonInfo> seasons(SessionContext ctx, UUID id) {
		Entry entry = load(ctx, id);
		return seasons.findForEntry(ctx, entry.getId())
			.stream()
			.map(s -> new SeasonInfo(s.getSeasonNumber(), s.getEpisodeCount()))
			.toList();
	}

	/** A live entry the session may see; a hidden one in normal mode is reported exactly like a missing one. */
	Entry load(SessionContext ctx, UUID id) {
		return entries.findLive(ctx, id).orElseThrow(NotFoundException::new);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Preparing results
	// -----------------------------------------------------------------------------------------------------------------

	/** The names of a director or creator list (step 20), in order. */
	private static List<String> names(List<Filmmaker> list) {
		return list.stream().map(Filmmaker::getName).toList();
	}

	EntryWithStates withStates(SessionContext ctx, Entry entry) {
		return withStates(ctx, List.of(entry)).getFirst();
	}

	Page<EntryWithStates> withStates(SessionContext ctx, Page<Entry> page) {
		return new PageImpl<>(withStates(ctx, page.getContent()), page.getPageable(), page.getTotalElements());
	}

	/**
	 * Labels filtered for the session, computed values (one query each for the whole batch), field states and the
	 * ranking's score (step 23.5: one query of the session's pool for the whole batch, each score against the ranked
	 * eligible entries the session can see). Runs inside the transaction, so everything the response needs is loaded.
	 */
	List<EntryWithStates> withStates(SessionContext ctx, List<Entry> list) {
		List<UUID> ids = list.stream().map(Entry::getId).toList();
		Map<UUID, ComputedValues> computed = computedValues.load(ctx, ids);
		RankingScores scores = ranking.scores(ctx, ids);
		return list.stream().map(e -> {
			VisibleLabels visible = labels.visible(ctx, e);
			ComputedValues values = computed.getOrDefault(e.getId(), ComputedValues.NONE);
			return new EntryWithStates(e, visible.tags(), visible.genres(), visible.studios(), visible.networks(),
					e.getComposer() == null ? null : e.getComposer().getName(), names(e.getDirectors()),
					names(e.getCreators()), values, fieldStates.states(e, visible, values, ctx.fullAccess()),
					scores.scoreOf(e.getId()), scores.isUnranked(e.getId()));
		}).toList();
	}

}
