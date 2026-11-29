package com.pmdb.service;

import com.pmdb.model.ExportedCollection;
import com.pmdb.model.ExportedData;
import com.pmdb.model.ExportedEntry;
import com.pmdb.model.ExportedRound;
import com.pmdb.model.RoundPlace;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.CollectionChild;
import com.pmdb.model.entity.CollectionMember;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EntryShort;
import com.pmdb.model.entity.RoundEntry;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.repository.CastRoleRepository;
import com.pmdb.repository.CollectionChildRepository;
import com.pmdb.repository.CollectionMemberRepository;
import com.pmdb.repository.CollectionRepository;
import com.pmdb.repository.ComposerRepository;
import com.pmdb.repository.FilmmakerRepository;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.EntryShortRepository;
import com.pmdb.repository.PersonRepository;
import com.pmdb.repository.RoundEntryRepository;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.WatchEventRepository;
import com.pmdb.repository.WatchthroughRepository;
import com.pmdb.repository.spec.EntrySorts;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The JSON export (plan.md: Backup &amp; export): every live entry the session may see with its watch events,
 * watchthroughs, seasons, tags, genres and unknown markers. Normal mode gets no hidden entry, no hidden tag or genre
 * and nothing that was read through a hidden entry; full mode gets everything. Trashed entries are not exported.
 * Step 23.6 (file version 7): the ranking rounds, whole, of exported entries only. Step 28 (file version 9): the
 * collections that exist for the session, with their parents and live members. Step 30 (file version 10): the shorts
 * of the exported entries.
 */
@Service
@Transactional(readOnly = true)
public class ExportService {

	private final EntryRepository entries;

	private final LabelService labels;

	private final SeriesSeasonRepository seasons;

	private final WatchEventRepository watchEvents;

	private final WatchthroughRepository watchthroughs;

	private final PersonRepository people;

	private final CastRoleRepository roles;

	private final ComposerRepository composers;

	private final FilmmakerRepository filmmakers;

	private final RoundEntryRepository roundEntries;

	private final CollectionRepository collections;

	private final CollectionChildRepository collectionLinks;

	private final CollectionMemberRepository collectionMembers;

	private final EntryShortRepository shorts;

	public ExportService(EntryRepository entries, LabelService labels, SeriesSeasonRepository seasons,
			WatchEventRepository watchEvents, WatchthroughRepository watchthroughs, PersonRepository people,
			CastRoleRepository roles, ComposerRepository composers, FilmmakerRepository filmmakers,
			RoundEntryRepository roundEntries, CollectionRepository collections,
			CollectionChildRepository collectionLinks, CollectionMemberRepository collectionMembers,
			EntryShortRepository shorts) {
		this.shorts = shorts;
		this.collections = collections;
		this.collectionLinks = collectionLinks;
		this.collectionMembers = collectionMembers;
		this.roundEntries = roundEntries;
		this.composers = composers;
		this.filmmakers = filmmakers;
		this.entries = entries;
		this.labels = labels;
		this.seasons = seasons;
		this.watchEvents = watchEvents;
		this.watchthroughs = watchthroughs;
		this.people = people;
		this.roles = roles;
	}

	/**
	 * All entries the session may see, oldest first, with their roles, and the actors (step 13): in normal mode exactly
	 * the actors of the roles it can see (not hidden, on a visible live entry); in full mode every actor, also one
	 * without a role or with roles only on trashed entries, so every picture and hidden flag survives a round trip.
	 */
	public ExportedData export(SessionContext ctx) {
		List<Entry> live = entries.findAllLive(ctx, Specification.unrestricted(), EntrySorts.OLDEST_FIRST);
		Map<UUID, List<SeriesSeason>> seasonsByEntry = byEntry(seasons.findAllVisible(ctx), SeriesSeason::getEntryId);
		Map<UUID, List<WatchEvent>> eventsByEntry = byEntry(watchEvents.findAllVisible(ctx), e -> e.getEntry().getId());
		Map<UUID, List<Watchthrough>> throughsByEntry = byEntry(watchthroughs.findAllVisible(ctx),
				w -> w.getEntry().getId());
		Map<UUID, List<CastRole>> castByEntry = byEntry(roles.findAllVisible(ctx), r -> r.getEntry().getId());
		// step 30: in their order per entry (the list is ordered, grouping keeps it)
		Map<UUID, List<EntryShort>> shortsByEntry = byEntry(shorts.findAllVisible(ctx), s -> s.getEntry().getId());
		List<ExportedEntry> exported = live.stream()
			.map(e -> new ExportedEntry(e, e.getUnknownFields(), labels.visibleTags(ctx, e), labels.visibleGenres(ctx, e),
					labels.visibleStudios(ctx, e), labels.visibleNetworks(ctx, e),
					seasonInfos(seasonsByEntry.getOrDefault(e.getId(), List.of())),
					eventsByEntry.getOrDefault(e.getId(), List.of()), throughsByEntry.getOrDefault(e.getId(), List.of()),
					castByEntry.getOrDefault(e.getId(), List.of()), e.getComposer() == null ? null : e.getComposer().getId(),
					ids(e.getDirectors()), ids(e.getCreators()), shortsByEntry.getOrDefault(e.getId(), List.of())))
			.toList();
		// step 15: normal mode exactly the composers of the exported entries, full mode every composer (also unused);
		// step 20: the same for the directors and creators
		return new ExportedData(people.findAllVisible(ctx), composers.findAllVisible(ctx),
				filmmakers.findAllVisible(ctx), exported, rounds(ctx), collections(ctx));
	}

	/**
	 * The collections of the export (step 28, plan.md → Feature 20 "Export and import"): every collection that exists
	 * for the session, by name ignoring case, then id, with its parents (all exist too) and its live direct member
	 * entries the session sees (all exported). So a file from the app never has an empty collection, and normal mode
	 * gets only normal collections (a normal collection has no hidden parent, child or entry; the reads filter anyway).
	 */
	private List<ExportedCollection> collections(SessionContext ctx) {
		Map<UUID, List<UUID>> parents = new LinkedHashMap<>();
		for (CollectionChild link : collectionLinks.findAllVisible(ctx)) {
			parents.computeIfAbsent(link.getChildId(), id -> new ArrayList<>()).add(link.getParentId());
		}
		Map<UUID, List<UUID>> members = new LinkedHashMap<>();
		for (CollectionMember member : collectionMembers.findAllVisible(ctx)) {
			members.computeIfAbsent(member.getCollectionId(), id -> new ArrayList<>()).add(member.getEntryId());
		}
		return collections.findAllVisible(ctx)
			.stream()
			.map(c -> new ExportedCollection(c, parents.getOrDefault(c.getId(), List.of()),
					members.getOrDefault(c.getId(), List.of())))
			.toList();
	}

	/**
	 * The ranking rounds of the export (step 23.6; step 32, plan.md → Feature 14 "Export, import and demo"): every
	 * round {@link RoundEntryRepository#findExportableRounds} gives, whole, oldest first. A round with a trashed entry or
	 * one the session can't see is left out whole (spec 15.5: rounds stay whole; in normal mode a round with a hidden
	 * entry is absent like one that never happened); normal mode exports only rounds of 5 entries, full mode rounds of 2
	 * to 5 (shortened by a permanent delete). The places are written in competition numbering over the round's entries
	 * ({@link RankingMath#competitionPlaces}), so a round a database holds from before step 32 with a gap (1, 2, 4, 5)
	 * goes out as 1, 2, 3, 4 and the file is valid for the import.
	 */
	private List<ExportedRound> rounds(SessionContext ctx) {
		Map<UUID, List<RoundEntry>> byRound = new LinkedHashMap<>();
		for (RoundEntry row : roundEntries.findExportableRounds(ctx)) {
			byRound.computeIfAbsent(row.getRoundId(), id -> new ArrayList<>()).add(row);
		}
		List<ExportedRound> result = new ArrayList<>();
		for (Map.Entry<UUID, List<RoundEntry>> round : byRound.entrySet()) {
			List<RoundEntry> rows = round.getValue(); // by place
			List<Integer> places = RankingMath.competitionPlaces(rows.stream().map(RoundEntry::getPlace).toList());
			List<RoundPlace> exported = new ArrayList<>();
			for (int i = 0; i < rows.size(); i++) {
				exported.add(new RoundPlace(rows.get(i).getEntryId(), places.get(i)));
			}
			result.add(new ExportedRound(round.getKey(), rows.getFirst().getSubmittedAt(), exported));
		}
		return result;
	}

	private static List<UUID> ids(List<Filmmaker> list) {
		return list.stream().map(Filmmaker::getId).toList();
	}

	private static List<SeasonInfo> seasonInfos(List<SeriesSeason> rows) {
		return rows.stream().map(s -> new SeasonInfo(s.getSeasonNumber(), s.getEpisodeCount())).toList();
	}

	private static <T> Map<UUID, List<T>> byEntry(List<T> rows, Function<T, UUID> entryId) {
		return rows.stream().collect(Collectors.groupingBy(entryId));
	}

}
