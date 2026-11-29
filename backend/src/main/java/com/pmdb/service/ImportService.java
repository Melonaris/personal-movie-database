package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryInput;
import com.pmdb.model.ImportFile;
import com.pmdb.model.ImportedCollection;
import com.pmdb.model.ImportedComposer;
import com.pmdb.model.ImportedFilmmaker;
import com.pmdb.model.ImportPreview;
import com.pmdb.model.ImportResult;
import com.pmdb.model.ImportedEntry;
import com.pmdb.model.ImportedPerson;
import com.pmdb.model.ImportedRound;
import com.pmdb.model.PlacedRound;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.SimilarEntry;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.CollectionChild;
import com.pmdb.model.entity.CollectionMember;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.model.entity.Composer;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.model.entity.CompanyLabel;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EntryShort;
import com.pmdb.model.entity.Person;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.repository.CastRoleRepository;
import com.pmdb.repository.CollectionChildRepository;
import com.pmdb.repository.CollectionMemberRepository;
import com.pmdb.repository.CollectionReachRepository;
import com.pmdb.repository.CollectionRepository;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.EntryShortRepository;
import com.pmdb.repository.PersonRepository;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.WatchEventRepository;
import com.pmdb.repository.WatchthroughRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The JSON import (plan.md: Backup &amp; export), in two steps: {@link #preview} reports what the file contains and which
 * entries look like ones that exist already, and changes nothing; {@link #importEntries} creates the entries, all or
 * none.
 * <p>
 * Entries are created from the file's values with the field rules of an ordinary create, except that a field the file
 * leaves empty stays MISSING, so it becomes a task ({@code needs_input} is not demanded of imported data). Watch events
 * (movies), watchthroughs (series) and seasons follow the rules of their own services. A file is always imported as new
 * entries: nothing existing is changed, and a duplicate is only reported (a warning, like in the add flow), never
 * merged.
 * <p>
 * <b>Ranking rounds</b> (step 23.6, file version 7; plan.md → Feature 14 "Export, import and demo"): the file's rounds
 * name its entries by their {@code id} in the file. They are stored and replayed in {@code submittedAt} order from the
 * starting values ({@link RankingService#storeAndReplay}), so the new entries' ratings follow from the rounds alone. A
 * round has 2 to 5 places (step 32, file version 11: a full export carries rounds a permanent delete shortened), in
 * both modes. A round naming an entry that isn't in the file is a 400 ({@code rounds[2].places[0].entry}); a round
 * naming a skipped entry is left out whole (rounds stay whole, spec 15.5). An older file has no rounds: its entries
 * come in unranked.
 * <p>
 * <b>Collections</b> (step 28, file version 9; plan.md → Feature 20 "Export and import"): always created new, never
 * matched by name, and checked with the rest of the file (all or nothing): ids required and unique, every parent a
 * collection of the file, no loop, every entry an entry of the file, and in a full import the kept-apart rules (no link
 * between a hidden and a not-hidden collection, no hidden entry in a not-hidden collection; a normal import makes
 * everything not hidden, which always fits). A collection that ends up without a member (none in the file, or only
 * skipped entries; recursively, one whose only members are such collections) is left out silently with its links, like
 * a skipped entry. The reach table is rebuilt once afterwards, under the collections' lock.
 * <p>
 * <b>Hidden mode:</b> {@code hidden} (of an entry, a label or a collection) only counts for a full session; the service ignores it for
 * a normal one, so everything imported in normal mode is visible. The duplicate check only sees what the session may
 * see ({@link EntryService#similar}), so a duplicate of a hidden entry is never reported in normal mode and creating it
 * works normally.
 */
@Service
@Transactional
public class ImportService {

	private final EntryService entryService;

	private final EntryRepository entries;

	private final FieldStateService fieldStates;

	private final LabelService labels;

	private final SeriesSeasonRepository seasons;

	private final WatchEventRepository watchEvents;

	private final WatchthroughRepository watchthroughs;

	private final PersonRepository people;

	private final CastRoleRepository roles;

	private final ComposerService composers;

	private final FilmmakerService filmmakers;

	private final RankingService ranking;

	private final CollectionRepository collections;

	private final CollectionChildRepository collectionLinks;

	private final CollectionMemberRepository collectionMembers;

	private final CollectionReachRepository collectionMaintenance;

	private final EntryShortRepository shorts;

	public ImportService(EntryService entryService, EntryRepository entries, FieldStateService fieldStates,
			LabelService labels, SeriesSeasonRepository seasons, WatchEventRepository watchEvents,
			WatchthroughRepository watchthroughs, PersonRepository people, CastRoleRepository roles,
			ComposerService composers, FilmmakerService filmmakers, RankingService ranking,
			CollectionRepository collections, CollectionChildRepository collectionLinks,
			CollectionMemberRepository collectionMembers, CollectionReachRepository collectionMaintenance,
			EntryShortRepository shorts) {
		this.shorts = shorts;
		this.collections = collections;
		this.collectionLinks = collectionLinks;
		this.collectionMembers = collectionMembers;
		this.collectionMaintenance = collectionMaintenance;
		this.ranking = ranking;
		this.composers = composers;
		this.filmmakers = filmmakers;
		this.entryService = entryService;
		this.entries = entries;
		this.fieldStates = fieldStates;
		this.labels = labels;
		this.seasons = seasons;
		this.watchEvents = watchEvents;
		this.watchthroughs = watchthroughs;
		this.people = people;
		this.roles = roles;
	}

	/** Checks the file and reports its counts and the likely duplicates. Nothing is written. */
	@Transactional(readOnly = true)
	public ImportPreview preview(SessionContext ctx, ImportFile importFile) {
		List<ImportedEntry> file = importFile.entries();
		validate(ctx, importFile, Set.of());
		List<ImportPreview.Duplicate> duplicates = new ArrayList<>();
		for (int i = 0; i < file.size(); i++) {
			EntryInput in = file.get(i).input();
			List<SimilarEntry> matches = entryService.similar(ctx, in.title(), in.type(), in.tmdbId());
			if (!matches.isEmpty()) {
				duplicates.add(new ImportPreview.Duplicate(i, in.title().strip(), matches));
			}
		}
		int movies = (int) file.stream().filter(e -> e.input().type() == EntryType.MOVIE).count();
		// step 28: the collections the import would create (nothing skipped: every entry with an id is created)
		Set<String> entryIds = new HashSet<>();
		file.stream().map(ImportedEntry::id).filter(Objects::nonNull).forEach(entryIds::add);
		return new ImportPreview(file.size(), movies, file.size() - movies,
				file.stream().mapToInt(e -> e.watchEvents().size()).sum(),
				file.stream().mapToInt(e -> e.watchthroughs().size()).sum(),
				keptCollections(importFile.collections(), entryIds).size(), duplicates);
	}

	/**
	 * Creates the entries of the file except those at the positions in {@code skip} (the duplicates the user chose not
	 * to import). Any invalid entry stops the whole import before anything is written. An entry without a creation time
	 * gets the import's start plus its file position in microseconds (the database's precision), so these entries are
	 * strictly ordered as in the file and the export (oldest first) keeps that order (review R48).
	 */
	public ImportResult importFile(SessionContext ctx, ImportFile importFile, Set<Integer> skip) {
		validate(ctx, importFile, skip);
		List<ImportedEntry> file = importFile.entries();
		Map<String, Person> actors = createPeople(ctx, importFile.people(), actorsToCreate(file, skip));
		Map<String, Composer> fileComposers = linkComposers(ctx, importFile.composers(), composersOnlySkipped(file, skip));
		Map<String, Filmmaker> fileFilmmakers = linkFilmmakers(ctx, importFile.filmmakers(),
				filmmakersOnlySkipped(file, skip));
		Instant start = Instant.now().truncatedTo(ChronoUnit.MICROS);
		int imported = 0;
		Map<String, Entry> byFileId = new HashMap<>();
		for (int i = 0; i < file.size(); i++) {
			if (!skip.contains(i)) {
				Entry entry = create(ctx, file.get(i), start.plus(i, ChronoUnit.MICROS), actors, fileComposers,
						fileFilmmakers);
				if (file.get(i).id() != null) {
					byFileId.put(file.get(i).id(), entry);
				}
				imported++;
			}
		}
		ranking.storeAndReplay(ctx, placedRounds(importFile.rounds(), byFileId));
		createCollections(importFile.collections(), byFileId);
		return new ImportResult(imported, file.size() - imported);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Validation
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Validates the actors and every entry not skipped; the errors are keyed by position: {@code people[2].name},
	 * {@code entries[3].title}, {@code entries[3].cast[0].person}.
	 */
	private void validate(SessionContext ctx, ImportFile importFile, Set<Integer> skip) {
		List<ImportedEntry> file = importFile.entries();
		Map<String, String> errors = new LinkedHashMap<>();
		Set<String> actorIds = validatePeople(importFile.people(), errors);
		Set<String> composerIds = validateComposers(importFile.composers(), errors);
		Set<String> filmmakerIds = validateFilmmakers(importFile.filmmakers(), errors);
		for (int i = 0; i < file.size(); i++) {
			if (!skip.contains(i)) {
				String prefix = "entries[" + i + "].";
				ImportedEntry e = file.get(i);
				if (e.composer() != null && !composerIds.contains(e.composer())) {
					errors.put(prefix + "composer", "is not a composer of the file");
				}
				validateLists(e, filmmakerIds).forEach((key, message) -> errors.put(prefix + key, message));
				validate(ctx, e, actorIds).forEach((key, message) -> errors.put(prefix + key, message));
			}
		}
		for (int index : skip) {
			if (index < 0 || index >= file.size()) {
				errors.put("skip", "Position " + index + " is not an entry of the file");
			}
		}
		validateRounds(importFile.rounds(), validateEntryIds(file, errors), errors);
		validateCollections(ctx, importFile.collections(), entryHiddenFlags(ctx, file), errors);
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
	}

	/**
	 * The entries' ids in the file (step 23.6): optional, but not blank and not used twice (skipped entries included:
	 * they are in the file). Returns them.
	 */
	private static Set<String> validateEntryIds(List<ImportedEntry> file, Map<String, String> errors) {
		Set<String> ids = new HashSet<>();
		for (int i = 0; i < file.size(); i++) {
			String id = file.get(i).id();
			if (id == null) {
				continue;
			}
			if (id.isBlank()) {
				errors.put("entries[" + i + "].id", "must not be blank");
			}
			else if (!ids.add(id)) {
				errors.put("entries[" + i + "].id", "is used by another entry of the file");
			}
		}
		return ids;
	}

	/**
	 * The file's rounds (step 23.6): each has an id not used by another round, a {@code submittedAt}, and 2 to 5 places
	 * (step 32) naming different entries of the file with valid places (competition numbering over the round's size,
	 * spec 6.1: 1, 2, 2, 4, 5 or 1, 2, 2, 4). Keyed by position: {@code rounds[2].places[0].entry}.
	 */
	private static void validateRounds(List<ImportedRound> rounds, Set<String> entryIds, Map<String, String> errors) {
		Set<String> roundIds = new HashSet<>();
		for (int i = 0; i < rounds.size(); i++) {
			ImportedRound round = rounds.get(i);
			String prefix = "rounds[" + i + "]";
			if (round == null) {
				errors.put(prefix, "must not be null");
				continue;
			}
			if (round.id() == null || round.id().isBlank()) {
				errors.put(prefix + ".id", "is required");
			}
			else if (!roundIds.add(round.id())) {
				errors.put(prefix + ".id", "is used by another round of the file");
			}
			if (round.submittedAt() == null) {
				errors.put(prefix + ".submittedAt", "is required");
			}
			List<ImportedRound.Place> places = round.places();
			if (places == null || places.size() < RankingService.MIN_STORED_ROUND_SIZE
					|| places.size() > RankingService.ROUND_SIZE) {
				errors.put(prefix + ".places", "must have " + RankingService.MIN_STORED_ROUND_SIZE + " to "
						+ RankingService.ROUND_SIZE + " places");
				continue;
			}
			boolean complete = true;
			for (int j = 0; j < places.size(); j++) {
				ImportedRound.Place place = places.get(j);
				String at = prefix + ".places[" + j + "]";
				if (place == null) {
					errors.put(at, "must not be null");
					complete = false;
					continue;
				}
				if (place.entry() == null || !entryIds.contains(place.entry())) {
					errors.put(at + ".entry", "is not an entry of the file");
					complete = false;
				}
				if (place.place() == null) {
					errors.put(at + ".place", "is required");
					complete = false;
				}
			}
			if (!complete) {
				continue;
			}
			if (places.stream().map(ImportedRound.Place::entry).distinct().count() != places.size()) {
				errors.put(prefix + ".places", "must name different entries");
			}
			else if (!RankingService.validPlaces(places.stream().map(ImportedRound.Place::place).toList())) {
				errors.put(prefix + ".places", "must be the places 1 to " + places.size()
						+ " of a round; tied entries share a place and the next place skips (1, 2, 2, 4)");
			}
		}
	}

	/**
	 * The file's rounds with the created entries (step 23.6). A round naming an entry the import skipped is left out
	 * whole: rounds stay whole (spec 15.5); keeping the rest of it would make up a round nobody ranked. The rounds were
	 * validated before.
	 */
	private static List<PlacedRound> placedRounds(List<ImportedRound> rounds, Map<String, Entry> byFileId) {
		List<PlacedRound> result = new ArrayList<>();
		for (ImportedRound round : rounds) {
			if (round.places().stream().allMatch(p -> byFileId.containsKey(p.entry()))) {
				Map<Entry, Integer> places = new LinkedHashMap<>();
				round.places().forEach(p -> places.put(byFileId.get(p.entry()), p.place()));
				result.add(new PlacedRound(round.submittedAt(), places));
			}
		}
		return result;
	}

	/**
	 * The hidden flag each entry of the file with an id gets from the import (step 28): its {@code hidden} for a full
	 * session, never for a normal one. The first entry of an id counts (a second one is an error of its own).
	 */
	private static Map<String, Boolean> entryHiddenFlags(SessionContext ctx, List<ImportedEntry> file) {
		Map<String, Boolean> flags = new HashMap<>();
		for (ImportedEntry e : file) {
			if (e.id() != null) {
				flags.putIfAbsent(e.id(), ctx.fullAccess() && Boolean.TRUE.equals(e.input().hidden()));
			}
		}
		return flags;
	}

	/**
	 * The file's collections (step 28, plan.md → Feature 20 "Export and import"), keyed by position
	 * ({@code collections[2].parents[0]}): each has an id not used by another collection, a name (1 to 100 characters)
	 * and a description of at most 2000; every parent is a collection of the file ("is not a collection of the file"),
	 * every entry an entry of the file by its id ("is not an entry of the file"; a skipped one included: it is in the
	 * file). In a full import a parent of the other flag is the kept-apart refusal ({@link CollectionService#MIXED}), and
	 * a hidden entry in a collection that is not hidden {@link CollectionService#HIDDEN_ENTRY}; a normal import makes
	 * everything not hidden, so neither can happen. A parent link that would close a loop (the collection already
	 * reaches the parent through the file's links before it, in file order; itself included) is
	 * {@link CollectionService#LOOP}; the mixed answer wins over the loop's (as in {@code CollectionService}). A parent
	 * or entry named twice counts once.
	 */
	private static void validateCollections(SessionContext ctx, List<ImportedCollection> list,
			Map<String, Boolean> entryHidden, Map<String, String> errors) {
		Map<String, ImportedCollection> byId = new HashMap<>();
		for (int i = 0; i < list.size(); i++) {
			ImportedCollection c = list.get(i);
			String prefix = "collections[" + i + "]";
			if (c == null) {
				errors.put(prefix, "must not be null");
				continue;
			}
			if (c.id() == null || c.id().isBlank()) {
				errors.put(prefix + ".id", "is required");
			}
			else if (byId.putIfAbsent(c.id(), c) != null) {
				errors.put(prefix + ".id", "is used by another collection of the file");
			}
			Map<String, String> own = new LinkedHashMap<>();
			CollectionService.name(c.name(), own);
			CollectionService.description(c.description(), own);
			own.forEach((key, message) -> errors.put(prefix + "." + key, message));
		}
		// the file's links so far (parent id -> child ids), for the loop check in file order
		Map<String, Set<String>> children = new HashMap<>();
		for (int i = 0; i < list.size(); i++) {
			ImportedCollection c = list.get(i);
			if (c == null) {
				continue;
			}
			String prefix = "collections[" + i + "]";
			// only the collection that owns its id takes part in the graph (a second one with that id is an error)
			boolean owner = c.id() != null && byId.get(c.id()) == c;
			for (int j = 0; j < c.parents().size(); j++) {
				String parentId = c.parents().get(j);
				String at = prefix + ".parents[" + j + "]";
				ImportedCollection parent = parentId == null ? null : byId.get(parentId);
				if (parent == null) {
					errors.put(at, "is not a collection of the file");
				}
				else if (ctx.fullAccess() && parent.hidden() != c.hidden()) {
					errors.put(at, CollectionService.MIXED);
				}
				else if (owner && !children.getOrDefault(parentId, Set.of()).contains(c.id())) {
					if (reaches(children, c.id(), parentId)) {
						errors.put(at, CollectionService.LOOP);
					}
					else {
						children.computeIfAbsent(parentId, id -> new HashSet<>()).add(c.id());
					}
				}
			}
			for (int j = 0; j < c.entries().size(); j++) {
				String entryId = c.entries().get(j);
				String at = prefix + ".entries[" + j + "]";
				if (entryId == null || !entryHidden.containsKey(entryId)) {
					errors.put(at, "is not an entry of the file");
				}
				else if (ctx.fullAccess() && entryHidden.get(entryId) && !c.hidden()) {
					errors.put(at, CollectionService.HIDDEN_ENTRY);
				}
			}
		}
	}

	/** Whether {@code from} reaches {@code to} through the links in {@code children} (itself included). */
	private static boolean reaches(Map<String, Set<String>> children, String from, String to) {
		Deque<String> todo = new ArrayDeque<>(List.of(from));
		Set<String> seen = new HashSet<>();
		while (!todo.isEmpty()) {
			String next = todo.pop();
			if (next.equals(to)) {
				return true;
			}
			if (seen.add(next)) {
				todo.addAll(children.getOrDefault(next, Set.of()));
			}
		}
		return false;
	}

	/**
	 * The ids of the file's collections the import creates (step 28): those with a member, that is one of
	 * {@code createdEntryIds} directly or a sub-collection that has one (so every parent of a kept collection is kept
	 * too). A collection without any (none in the file, or only skipped entries; recursively, one whose only members are
	 * such collections) is left out with its links. The collections were validated before.
	 */
	private static Set<String> keptCollections(List<ImportedCollection> list, Set<String> createdEntryIds) {
		Map<String, ImportedCollection> byId = new HashMap<>();
		list.forEach(c -> byId.putIfAbsent(c.id(), c));
		Set<String> kept = new HashSet<>();
		Deque<String> todo = new ArrayDeque<>();
		for (ImportedCollection c : byId.values()) {
			if (c.entries().stream().anyMatch(createdEntryIds::contains)) {
				todo.push(c.id());
			}
		}
		while (!todo.isEmpty()) {
			String id = todo.pop();
			if (kept.add(id)) {
				todo.addAll(byId.get(id).parents());
			}
		}
		return kept;
	}

	private Map<String, String> validate(SessionContext ctx, ImportedEntry e, Set<String> actorIds) {
		Map<String, String> errors = new LinkedHashMap<>();
		EntryInput input = e.input();
		if (input.type() == null) {
			errors.put("type", "Type is required");
			return errors;
		}
		Entry scratch = new Entry(input.type(), null);
		fieldStates.prepare(scratch, input, ctx.fullAccess(), true, errors);
		SeasonRules.validate(input.type(), input.seasons(), errors);
		validateLabels(e, errors);
		validateWatchData(e, errors);
		validateCast(e, actorIds, errors);
		validateShorts(e, errors);
		return errors;
	}

	/**
	 * The entry's shorts (step 30, file version 10): each {@code video} by the shorts rule ({@link ShortLinks}), no
	 * repeat within the entry, at most {@link ShortService#MAX_PER_ENTRY}. Titles are taken as the file has them. An
	 * Instagram Reel of a file written before step 30.10 ({@link ShortLinks#isRemovedInstagramKey}) is left out: no
	 * error, and it doesn't count toward the limit.
	 */
	private static void validateShorts(ImportedEntry e, Map<String, String> errors) {
		if (keptShorts(e).size() > ShortService.MAX_PER_ENTRY) {
			errors.put("shorts", "must have at most " + ShortService.MAX_PER_ENTRY + " shorts");
			return;
		}
		Set<String> keys = new HashSet<>();
		for (int k = 0; k < e.shorts().size(); k++) {
			String video = e.shorts().get(k).video();
			if (ShortLinks.isRemovedInstagramKey(video)) {
				continue;
			}
			String key = ShortLinks.key(video);
			if (key == null) {
				errors.put("shorts[" + k + "]", ShortLinks.MESSAGE);
			}
			else if (!keys.add(key)) {
				errors.put("shorts[" + k + "]", "repeats a short of this entry");
			}
		}
	}

	/** The entry's shorts without the Instagram Reels the app no longer has (step 30.10), in the file's order. */
	private static List<ImportedEntry.Short> keptShorts(ImportedEntry e) {
		return e.shorts().stream().filter(s -> !ShortLinks.isRemovedInstagramKey(s.video())).toList();
	}

	/** The file's actors (step 13); returns their ids. */
	private static Set<String> validatePeople(List<ImportedPerson> people, Map<String, String> errors) {
		Set<String> ids = new HashSet<>();
		for (int i = 0; i < people.size(); i++) {
			ImportedPerson p = people.get(i);
			String prefix = "people[" + i + "].";
			if (p.id() == null || p.id().isBlank()) {
				errors.put(prefix + "id", "is required");
			}
			else if (!ids.add(p.id())) {
				errors.put(prefix + "id", "is used by another actor of the file");
			}
			String name = p.name() == null ? "" : p.name().strip();
			if (name.isEmpty() || name.length() > CastService.MAX_NAME) {
				errors.put(prefix + "name", "must be 1 to " + CastService.MAX_NAME + " characters");
			}
			if (p.tmdbPersonId() != null && p.tmdbPersonId() < 1) {
				errors.put(prefix + "tmdbPersonId", "must be at least 1");
			}
			if (p.pictureUrl() != null && !PictureUrls.valid(p.pictureUrl())) {
				errors.put(prefix + "pictureUrl", PictureUrls.MESSAGE);
			}
			if (p.tmdbProfilePath() != null && !PictureUrls.isTmdbProfilePath(p.tmdbProfilePath())) {
				errors.put(prefix + "tmdbProfilePath", "must be a TMDB image path like /abc.jpg");
			}
		}
		return ids;
	}

	/** The file's composers (step 15); returns their ids. */
	private static Set<String> validateComposers(List<ImportedComposer> list, Map<String, String> errors) {
		Set<String> ids = new HashSet<>();
		for (int i = 0; i < list.size(); i++) {
			ImportedComposer c = list.get(i);
			String prefix = "composers[" + i + "].";
			if (c == null) {
				errors.put("composers[" + i + "]", "must not be null");
				continue;
			}
			if (c.id() == null || c.id().isBlank()) {
				errors.put(prefix + "id", "is required");
			}
			else if (!ids.add(c.id())) {
				errors.put(prefix + "id", "is used by another composer of the file");
			}
			String name = c.name() == null ? "" : c.name().strip();
			if (name.isEmpty() || name.length() > Composer.MAX_NAME) {
				errors.put(prefix + "name", "must be 1 to " + Composer.MAX_NAME + " characters");
			}
			if (c.tmdbPersonId() != null && c.tmdbPersonId() < 1) {
				errors.put(prefix + "tmdbPersonId", "must be at least 1");
			}
		}
		return ids;
	}

	/** The file's directors and creators (step 20, the composers' rules); returns their ids. */
	private static Set<String> validateFilmmakers(List<ImportedFilmmaker> list, Map<String, String> errors) {
		Set<String> ids = new HashSet<>();
		for (int i = 0; i < list.size(); i++) {
			ImportedFilmmaker f = list.get(i);
			String prefix = "filmmakers[" + i + "].";
			if (f == null) {
				errors.put("filmmakers[" + i + "]", "must not be null");
				continue;
			}
			if (f.id() == null || f.id().isBlank()) {
				errors.put(prefix + "id", "is required");
			}
			else if (!ids.add(f.id())) {
				errors.put(prefix + "id", "is used by another filmmaker of the file");
			}
			String name = f.name() == null ? "" : f.name().strip();
			if (name.isEmpty() || name.length() > Filmmaker.MAX_NAME) {
				errors.put(prefix + "name", "must be 1 to " + Filmmaker.MAX_NAME + " characters");
			}
			if (f.tmdbPersonId() != null && f.tmdbPersonId() < 1) {
				errors.put(prefix + "tmdbPersonId", "must be at least 1");
			}
		}
		return ids;
	}

	/**
	 * An entry's director and creator lists (step 20): every item names a filmmaker of the file (a repeated one counts
	 * once), at most {@link FilmmakerService#MAX_NAMES}. That a list fits the entry's type is the field rules' check.
	 */
	private static Map<String, String> validateLists(ImportedEntry e, Set<String> filmmakerIds) {
		Map<String, String> errors = new LinkedHashMap<>();
		// a fixed order, so the errors of a 400 come in the same order every time
		Map<String, List<String>> lists = new LinkedHashMap<>();
		lists.put("directors", e.directors());
		lists.put("creators", e.creators());
		for (Map.Entry<String, List<String>> list : lists.entrySet()) {
			List<String> refs = list.getValue();
			for (int j = 0; j < refs.size(); j++) {
				if (refs.get(j) == null || !filmmakerIds.contains(refs.get(j))) {
					errors.put(list.getKey() + "[" + j + "]", "is not a filmmaker of the file");
				}
			}
			if (new HashSet<>(refs).size() > FilmmakerService.MAX_NAMES) {
				errors.put(list.getKey(), "must have at most " + FilmmakerService.MAX_NAMES + " names");
			}
		}
		return errors;
	}

	/** The rules of a role (those of {@code addCast} and the role edit); {@code person} must be an actor of the file. */
	private static void validateCast(ImportedEntry e, Set<String> actorIds, Map<String, String> errors) {
		for (int j = 0; j < e.cast().size(); j++) {
			ImportedEntry.Role r = e.cast().get(j);
			String prefix = "cast[" + j + "].";
			if (r.person() == null || !actorIds.contains(r.person())) {
				errors.put(prefix + "person", "is not an actor of the file");
			}
			if (r.character() != null && r.character().strip().length() > CastService.MAX_CHARACTER) {
				errors.put(prefix + "character", "must be at most " + CastService.MAX_CHARACTER + " characters");
			}
			if (r.order() != null && r.order() < 0) {
				errors.put(prefix + "order", "must be at least 0");
			}
			if (r.episodeCount() != null && e.input().type() != EntryType.SERIES) {
				errors.put(prefix + "episodeCount", "is for series only");
			}
			else if (r.episodeCount() != null && r.episodeCount() < 0) {
				errors.put(prefix + "episodeCount", "must be at least 0");
			}
		}
	}

	private static void validateLabels(ImportedEntry e, Map<String, String> errors) {
		if (e.tags().stream().anyMatch(t -> t.name() == null || t.name().isBlank())) {
			errors.put("tags", "must be a list of names");
		}
		if (e.genres().stream().anyMatch(g -> g.name() == null || g.name().isBlank())) {
			errors.put("genres", "must be a list of names");
		}
		else if (e.genres().stream().anyMatch(g -> g.tmdbGenreId() != null && g.tmdbGenreId() < 1)) {
			errors.put("genres", "TMDB genre ids must be at least 1");
		}
		// step 21: studios and networks, the genres' rules plus the label length
		Map<String, List<ImportedEntry.Company>> companies = new LinkedHashMap<>();
		companies.put("studios", e.studios());
		companies.put("networks", e.networks());
		companies.forEach((key, list) -> {
			if (list.stream().anyMatch(c -> c.name() == null || c.name().isBlank())) {
				errors.put(key, "must be a list of names");
			}
			else if (list.stream().anyMatch(c -> c.name().strip().length() > CompanyLabel.MAX_NAME)) {
				errors.put(key, "names must be at most " + CompanyLabel.MAX_NAME + " characters");
			}
			else if (list.stream().anyMatch(c -> c.tmdbId() != null && c.tmdbId() < 1)) {
				errors.put(key, "TMDB ids must be at least 1");
			}
		});
	}

	/** The rules of {@code WatchEventService} (movies only, a date) and {@code WatchthroughService} (series only). */
	private static void validateWatchData(ImportedEntry e, Map<String, String> errors) {
		EntryType type = e.input().type();
		if (type != EntryType.MOVIE && !e.watchEvents().isEmpty()) {
			errors.put("watchEvents", "Watch events are for movies only");
		}
		else if (e.watchEvents().stream().anyMatch(w -> w.watchedOn() == null)) {
			errors.put("watchEvents", "every viewing needs a watchedOn date");
		}
		if (type != EntryType.SERIES && !e.watchthroughs().isEmpty()) {
			errors.put("watchthroughs", "Watchthroughs are for series only");
		}
		else if (e.watchthroughs().stream().anyMatch(w -> w.status() == null)) {
			errors.put("watchthroughs", "every watchthrough needs a status");
		}
		else if (e.watchthroughs().stream().filter(w -> w.status() == WatchthroughStatus.IN_PROGRESS).count() > 1) {
			errors.put("watchthroughs", "There can only be one watchthrough in progress");
		}
		else {
			checkProgress(e, errors);
		}
	}

	/** Progress against the file's seasons, and the dates, of every watchthrough. */
	private static void checkProgress(ImportedEntry e, Map<String, String> errors) {
		List<SeasonInfo> seasons = e.input().seasons() == null ? List.of() : e.input().seasons();
		List<ImportedEntry.Watchthrough> list = e.watchthroughs();
		for (int i = 0; i < list.size(); i++) {
			ImportedEntry.Watchthrough w = list.get(i);
			String prefix = "watchthroughs[" + i + "].";
			try {
				SeasonRules.checkProgress(seasons, w.currentSeason(), w.currentEpisode());
			}
			catch (FieldValidationException ex) {
				ex.errors().forEach((key, message) -> errors.put(prefix + key, message));
			}
			if (w.startedOn() != null && w.finishedOn() != null && w.finishedOn().isBefore(w.startedOn())) {
				errors.put(prefix + "finishedOn", "must not be before the start date");
			}
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Creating
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Creates one validated entry with its labels, seasons and watch data; it keeps the file's creation time, else it
	 * gets {@code fallbackCreatedAt}. Returns the created entry.
	 */
	private Entry create(SessionContext ctx, ImportedEntry e, Instant fallbackCreatedAt, Map<String, Person> actors,
			Map<String, Composer> fileComposers, Map<String, Filmmaker> fileFilmmakers) {
		EntryInput input = e.input();
		Entry entry = new Entry(input.type(), null);
		fieldStates.prepare(entry, input, ctx.fullAccess(), true, new LinkedHashMap<>()).run();
		entry.setHidden(ctx.fullAccess() && Boolean.TRUE.equals(input.hidden()));
		entry.setCreatedAt(e.createdAt() != null ? e.createdAt() : fallbackCreatedAt);
		labels.link(ctx, entry, e.tags(), e.genres());
		labels.linkCompanies(ctx, entry, e.studios(), e.networks());
		entry.setComposer(e.composer() == null ? null : fileComposers.get(e.composer()));
		// step 20: the lists in the file's order, a filmmaker named twice (or two file ids of one row) once
		entry.getDirectors().addAll(distinct(e.directors(), fileFilmmakers));
		entry.getCreators().addAll(distinct(e.creators(), fileFilmmakers));
		entries.save(entry);
		if (input.seasons() != null && !input.seasons().isEmpty()) {
			seasons.replace(ctx, entry.getId(), input.seasons()
				.stream()
				.map(s -> new SeriesSeason(entry.getId(), s.seasonNumber(), s.episodeCount()))
				.toList());
		}
		for (ImportedEntry.WatchEvent w : e.watchEvents()) {
			watchEvents.save(new WatchEvent(entry, w.watchedOn(), clean(w.note())));
		}
		for (ImportedEntry.Watchthrough w : e.watchthroughs()) {
			Watchthrough through = new Watchthrough(entry, w.startedOn());
			through.setStatus(w.status());
			through.setFinishedOn(w.finishedOn());
			through.setCurrentSeason(w.currentSeason());
			through.setCurrentEpisode(w.currentEpisode());
			watchthroughs.save(through);
		}
		// roles; a role repeated on the entry (same file actor, same character ignoring case and extra spaces) counts
		// once, like addCast's duplicate skip (review R60)
		Set<String> pairs = new HashSet<>();
		for (ImportedEntry.Role r : e.cast()) {
			Person person = actors.get(r.person());
			if (pairs.add(CharacterNames.pair(person.getId(), r.character()))) {
				roles.save(new CastRole(entry, person, clean(r.character()), r.voice(), r.order(), r.episodeCount()));
			}
		}
		// step 30: the shorts in the file's order (without the removed Instagram Reels, step 30.10); YouTube is never
		// asked for a title here
		int position = 0;
		for (ImportedEntry.Short s : keptShorts(e)) {
			shorts.save(new EntryShort(entry, ShortLinks.key(s.video()),
					s.title() == null ? null : ShortTitles.clean(s.title()), position++));
		}
		return entry;
	}

	/**
	 * Creates the file's collections that have a member among the created entries (step 28, {@link #keptCollections}),
	 * in file order, as new collections, with their links to the other created ones and their created member entries,
	 * each once; then rebuilds the reach table once. Under the collections' lock, like every collection write. The
	 * collections were validated before, so every link joins two collections of the same flag (in a normal import none
	 * is hidden) and a not-hidden collection gets no hidden entry.
	 */
	private void createCollections(List<ImportedCollection> list, Map<String, Entry> byFileId) {
		Set<String> kept = keptCollections(list, byFileId.keySet());
		if (kept.isEmpty()) {
			return;
		}
		collectionMaintenance.lock();
		Map<String, ImportedCollection> fileCollections = new LinkedHashMap<>();
		Map<String, EntryCollection> created = new HashMap<>();
		for (ImportedCollection c : list) {
			if (kept.contains(c.id()) && !created.containsKey(c.id())) {
				Map<String, String> checked = new HashMap<>();
				fileCollections.put(c.id(), c);
				created.put(c.id(), collections.save(new EntryCollection(CollectionService.name(c.name(), checked),
						CollectionService.description(c.description(), checked), c.hidden())));
			}
		}
		for (ImportedCollection c : fileCollections.values()) {
			EntryCollection child = created.get(c.id());
			for (String parentId : new LinkedHashSet<>(c.parents())) {
				collectionLinks.save(CollectionChild.between(created.get(parentId), child));
			}
			Set<UUID> members = new LinkedHashSet<>();
			c.entries().stream().filter(byFileId::containsKey).forEach(id -> members.add(byFileId.get(id).getId()));
			for (UUID entryId : members) {
				collectionMembers.save(new CollectionMember(child.getId(), entryId));
			}
		}
		collectionMaintenance.rebuild();
	}

	private static List<Filmmaker> distinct(List<String> refs, Map<String, Filmmaker> fileFilmmakers) {
		Map<java.util.UUID, Filmmaker> result = new java.util.LinkedHashMap<>();
		refs.forEach(ref -> {
			Filmmaker f = fileFilmmakers.get(ref);
			result.putIfAbsent(f.getId(), f);
		});
		return List.copyOf(result.values());
	}

	/**
	 * The file's directors and creators only skipped entries name (step 20, like the composers): they are not created.
	 * Filmmakers no entry names (a full export's unused ones) are, so a round trip keeps them.
	 */
	private static Set<String> filmmakersOnlySkipped(List<ImportedEntry> file, Set<Integer> skip) {
		Set<String> named = new HashSet<>();
		Set<String> namedByImported = new HashSet<>();
		for (int i = 0; i < file.size(); i++) {
			List<String> refs = new ArrayList<>(file.get(i).directors());
			refs.addAll(file.get(i).creators());
			named.addAll(refs);
			if (!skip.contains(i)) {
				namedByImported.addAll(refs);
			}
		}
		named.removeAll(namedByImported);
		return named;
	}

	/**
	 * The file's directors and creators by their id in the file (step 20), linked or created by
	 * {@link FilmmakerService} like the composers, except those only skipped entries name.
	 */
	private Map<String, Filmmaker> linkFilmmakers(SessionContext ctx, List<ImportedFilmmaker> file,
			Set<String> onlySkipped) {
		Map<String, Filmmaker> result = new HashMap<>();
		for (ImportedFilmmaker f : file) {
			if (!onlySkipped.contains(f.id())) {
				result.put(f.id(), filmmakers.link(ctx, f.name().strip(), f.tmdbPersonId()));
			}
		}
		return result;
	}

	/**
	 * The file composers only skipped entries name (step 15, like the actors of review R61): they are not created.
	 * Composers no entry names (a full export's unused ones) are, so a round trip keeps them.
	 */
	private static Set<String> composersOnlySkipped(List<ImportedEntry> file, Set<Integer> skip) {
		Set<String> named = new HashSet<>();
		Set<String> namedByImported = new HashSet<>();
		for (int i = 0; i < file.size(); i++) {
			String ref = file.get(i).composer();
			if (ref != null) {
				named.add(ref);
				if (!skip.contains(i)) {
					namedByImported.add(ref);
				}
			}
		}
		named.removeAll(namedByImported);
		return named;
	}

	/**
	 * The file's composers by their id in the file (step 15), linked or created by {@link ComposerService} (by TMDB
	 * person id, else by name ignoring case; an existing composer only gets a missing TMDB person id), except those only
	 * skipped entries name. Every composer of the file was validated before.
	 */
	private Map<String, Composer> linkComposers(SessionContext ctx, List<ImportedComposer> file, Set<String> onlySkipped) {
		Map<String, Composer> result = new HashMap<>();
		for (ImportedComposer c : file) {
			if (!onlySkipped.contains(c.id())) {
				result.put(c.id(), composers.link(ctx, c.name().strip(), c.tmdbPersonId()));
			}
		}
		return result;
	}

	/**
	 * Which file actors the import creates or links (review R61): those a role of an imported entry names, and those no
	 * entry of the file names at all (a full export's roleless actors, so a round trip keeps them). Actors only skipped
	 * entries name are left out: skipping an entry leaves nothing of it behind. {@code null} stands for "every actor"
	 * when nothing is skipped.
	 */
	private static Set<String> actorsToCreate(List<ImportedEntry> file, Set<Integer> skip) {
		if (skip.isEmpty()) {
			return null;
		}
		Set<String> named = new HashSet<>();
		Set<String> namedByImported = new HashSet<>();
		for (int i = 0; i < file.size(); i++) {
			for (ImportedEntry.Role r : file.get(i).cast()) {
				named.add(r.person());
				if (!skip.contains(i)) {
					namedByImported.add(r.person());
				}
			}
		}
		Set<String> onlySkipped = new HashSet<>(named);
		onlySkipped.removeAll(namedByImported);
		return onlySkipped;
	}

	/**
	 * The file's actors, by their id in the file (step 13), except those {@code onlySkipped} names (review R61; null =
	 * none left out). One with a TMDB person id is linked to the existing actor of that id, hidden or not, like
	 * {@code addCast} (never a duplicate; residual risks 4 and 7), or created; one without is always created (names are
	 * not unique). A created actor takes the file's name, picture, unknown mark (step 25; ignored with a picture), TMDB
	 * profile path and, for a full session only,
	 * {@code hidden}; an existing actor is never changed. Every actor of the file was validated before.
	 */
	private Map<String, Person> createPeople(SessionContext ctx, List<ImportedPerson> file, Set<String> onlySkipped) {
		Map<String, Person> result = new HashMap<>();
		for (ImportedPerson p : file) {
			if (onlySkipped != null && onlySkipped.contains(p.id())) {
				continue;
			}
			Person person = p.tmdbPersonId() == null ? null : people.findForLinking(ctx, p.tmdbPersonId()).orElse(null);
			if (person == null) {
				person = new Person(p.tmdbPersonId(), p.name().strip(), p.tmdbProfilePath());
				person.setPictureUrl(p.pictureUrl() == null ? null : PictureUrls.check(p.pictureUrl(), "pictureUrl"));
				// step 25: the unknown mark only counts without a picture (the picture wins)
				person.setPictureUnknown(p.pictureUnknown() && person.getPictureUrl() == null);
				person.setHidden(ctx.fullAccess() && p.hidden());
				person = people.save(person);
			}
			result.put(p.id(), person);
		}
		return result;
	}

	/** Trimmed; blank counts as no note (like {@code WatchEventService}). */
	private static String clean(String note) {
		return note == null || note.isBlank() ? null : note.strip();
	}

}
