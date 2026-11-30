package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryScore;
import com.pmdb.model.PickedRound;
import com.pmdb.model.PlacedRound;
import com.pmdb.model.RankingScores;
import com.pmdb.model.RankingState;
import com.pmdb.model.RankingStatus;
import com.pmdb.model.RoundPlace;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.RoundEntry;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.RankingMaintenanceRepository;
import com.pmdb.repository.RoundEntryRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The entry ranking (step 23, plan.md → Feature 14; the method in ranking-spec.md): picking rounds, applying submitted
 * ones, the build-up check and the scores. Everything works on the session's <b>pool</b>, its eligible entries
 * ({@link EntryRepository#findEligibleForRanking}: live, visible to the session, with watch history), so normal mode
 * never picks, counts or compares against a hidden entry (spec 15.2, 15.3). The math is in {@link RankingMath}.
 * <p>
 * The rating is shared by both modes (spec 15.1): {@link #applyRound} changes the entries whichever mode the round was
 * done in. The values never leave the server; callers only send {@link EntryScore}s.
 * <p>
 * Rounds over the API (step 23.4): {@link #pick} returns a round with its token ({@link RoundTokens}), and
 * {@link #submit} stores a round the session was given. Ranking is not an edit: it never moves an entry's
 * {@code updatedAt}.
 * <p>
 * <b>Permanent delete</b> (step 32, plan.md → Feature 14 "Permanent delete and the rounds"): {@link #permanentDelete}
 * runs the trash's delete under the ranking's lock and then rebuilds the whole ranking from the rounds left, through
 * {@link RankingMaintenanceRepository}, the documented unfiltered exception only this service calls. The same lock is
 * taken by {@link #submit} before it reads the pool and by {@link #storeAndReplay} before it stores, so none of the
 * three overwrites another's ratings.
 */
@Service
@Transactional(readOnly = true)
public class RankingService {

	/** Entries per picked and submitted round; with fewer eligible entries there is no round. */
	public static final int ROUND_SIZE = RankingMath.ROUND_SIZE;

	/**
	 * The fewest entries a stored (and so an imported) round may have (step 32): a permanent delete shortens a round,
	 * so stored rounds have 2 to {@link #ROUND_SIZE} entries.
	 */
	public static final int MIN_STORED_ROUND_SIZE = RankingMath.MIN_STORED_ROUND_SIZE;

	/**
	 * The one answer to every refused submit (400 {@code {"errors": {"round": ...}}}): a bad, expired or foreign token,
	 * other entries, invalid places, an entry no longer in the pool, a round already stored. Never says which.
	 */
	public static final String INVALID_ROUND_KEY = "round";

	public static final String INVALID_ROUND_MESSAGE = "can't be saved; rank a new round";

	private final EntryRepository entries;

	private final RoundEntryRepository roundEntries;

	private final RankingMaintenanceRepository maintenance;

	private final RoundTokens tokens;

	private final ScoreCurve curve;

	private final Clock clock;

	private final Random random = new Random();

	public RankingService(EntryRepository entries, RoundEntryRepository roundEntries,
			RankingMaintenanceRepository maintenance, RoundTokens tokens, ScoreCurve curve, Clock clock) {
		this.entries = entries;
		this.roundEntries = roundEntries;
		this.maintenance = maintenance;
		this.tokens = tokens;
		this.curve = curve;
		this.clock = clock;
	}

	/**
	 * {@link #pickRound} with a new random round id and its token for this session ({@link RoundTokens}); empty below 5
	 * eligible entries. Stores nothing.
	 *
	 * @param sessionToken the session's raw token (the cookie value), which the round token is bound to
	 */
	public Optional<PickedRound> pick(SessionContext ctx, String sessionToken, UUID include) {
		return pickRound(ctx, include).map(round -> {
			RoundTokens.Round signed = new RoundTokens.Round(UUID.randomUUID(),
					round.stream().map(Entry::getId).toList());
			return new PickedRound(tokens.issue(signed, clock.instant(), sessionToken), round);
		});
	}

	/**
	 * Stores a submitted round (spec 3, 14.4): in one transaction its 5 {@code round_entry} rows and the new ratings of
	 * its entries. Refused with the same {@link FieldValidationException} ({@link #INVALID_ROUND_KEY}) whatever the
	 * reason: the token isn't valid for this session (signature, session, older than 24 hours), the places don't name
	 * exactly the token's 5 entries or aren't valid places ({@link #validPlaces}), one of the entries has left the
	 * session's pool since the pick (trashed, its last watch log removed, hidden in normal mode), or the round was
	 * already stored. The ranking's lock is taken before the pool is read (step 32), so a permanent delete's rebuild
	 * running at the same moment either finishes first (and the round starts from its values) or waits for this round.
	 */
	@Transactional
	public void submit(SessionContext ctx, String sessionToken, String token, List<RoundPlace> places) {
		RoundTokens.Round round = tokens.verify(token, sessionToken, clock.instant()).orElseThrow(RankingService::invalid);
		if (places == null || places.size() != ROUND_SIZE
				|| places.stream().anyMatch(p -> p == null || p.entryId() == null || p.place() == null)) {
			throw invalid();
		}
		Set<UUID> submitted = places.stream().map(RoundPlace::entryId).collect(Collectors.toSet());
		if (submitted.size() != ROUND_SIZE || !submitted.equals(Set.copyOf(round.entryIds()))
				|| !validPlaces(places.stream().map(RoundPlace::place).toList())) {
			throw invalid();
		}
		maintenance.lock();
		Map<UUID, Entry> pool = entries.findEligibleForRanking(ctx)
			.stream()
			.collect(Collectors.toMap(Entry::getId, Function.identity()));
		if (!pool.keySet().containsAll(submitted)) {
			throw invalid();
		}
		Instant submittedAt = clock.instant();
		Map<Entry, Integer> placed = new LinkedHashMap<>();
		for (RoundPlace place : places) {
			placed.put(pool.get(place.entryId()), place.place());
			roundEntries.save(new RoundEntry(round.roundId(), place.entryId(), place.place(), submittedAt));
		}
		try {
			roundEntries.flush();
		}
		catch (DataIntegrityViolationException e) {
			// the primary key (round_id, entry_id): this round was stored before
			throw invalid();
		}
		applyRound(ctx, placed);
	}

	private static FieldValidationException invalid() {
		return new FieldValidationException(INVALID_ROUND_KEY, INVALID_ROUND_MESSAGE);
	}

	/**
	 * The 5 entries of the session's next round (spec 5), in a random display order (spec 5.3); empty when the session
	 * has fewer than 5 eligible entries.
	 *
	 * @param include an entry that must be in the round (spec 14.2: one that just became eligible), or null; an id that
	 * isn't in the session's pool (unknown, hidden in normal mode, trashed, without watch history) is ignored like a
	 * missing one
	 */
	public Optional<List<Entry>> pickRound(SessionContext ctx, UUID include) {
		List<Entry> pool = entries.findEligibleForRanking(ctx);
		if (pool.size() < ROUND_SIZE) {
			return Optional.empty();
		}
		Map<UUID, Entry> byId = pool.stream().collect(Collectors.toMap(Entry::getId, Function.identity()));
		List<Entry> round = new ArrayList<>(RankingMath.pickRound(states(pool), random, include)
			.stream()
			.map(state -> byId.get(state.id()))
			.toList());
		Collections.shuffle(round, random);
		return Optional.of(round);
	}

	/** Build-up (spec 14.1): the session has at least 5 eligible entries and one of them is below 6 rounds. */
	public boolean needsRounds(SessionContext ctx) {
		return RankingMath.needsRounds(states(entries.findEligibleForRanking(ctx)));
	}

	/** {@link #needsRounds}, whether a round can be picked, and how many eligible entries are unranked. */
	public RankingStatus status(SessionContext ctx) {
		List<RankingState> pool = states(entries.findEligibleForRanking(ctx));
		return new RankingStatus(RankingMath.needsRounds(pool), pool.size() >= ROUND_SIZE,
				pool.stream().filter(state -> !state.ranked()).count());
	}

	/**
	 * Score, certainty and likely range of the session's ranked eligible entries, each compared against the other
	 * ranked eligible entries the session can see (spec 8, 15.2) and put through the score curve ({@link ScoreCurve}),
	 * plus the ids of its unranked eligible entries.
	 */
	public RankingScores scores(SessionContext ctx) {
		List<RankingState> pool = states(entries.findEligibleForRanking(ctx));
		Set<UUID> unranked = pool.stream()
			.filter(state -> !state.ranked())
			.map(RankingState::id)
			.collect(Collectors.toSet());
		return new RankingScores(RankingMath.scores(pool, curve::score), unranked);
	}

	/**
	 * {@link #scores(SessionContext)} of only these entries (step 23.5: what an entry response carries). Each score is
	 * still computed against all of the session's ranked eligible entries; an id outside the session's pool (not
	 * eligible, trashed, hidden in normal mode, unknown) is in neither part of the result.
	 */
	public RankingScores scores(SessionContext ctx, Collection<UUID> ids) {
		if (ids.isEmpty()) {
			return new RankingScores(Map.of(), Set.of());
		}
		Set<UUID> wanted = Set.copyOf(ids);
		List<RankingState> pool = states(entries.findEligibleForRanking(ctx));
		Set<UUID> unranked = pool.stream()
			.filter(state -> !state.ranked() && wanted.contains(state.id()))
			.map(RankingState::id)
			.collect(Collectors.toSet());
		return new RankingScores(RankingMath.scores(pool, wanted::contains, curve::score), unranked);
	}

	/**
	 * Whether these are the places of a stored round (spec 6.1): 2 to 5 places (step 32), place 1 best, in competition
	 * numbering over their number (tied entries share a place and the next place skips: 1, 2, 2, 4, 5 or 1, 2, 2, 4), in
	 * any order. {@link #submit} also demands exactly 5.
	 */
	public static boolean validPlaces(List<Integer> places) {
		return RankingMath.validPlaces(places);
	}

	/**
	 * Applies a submitted round to its 5 entries (spec 6: one Glicko-1 rating period from the values before the round;
	 * ties count half). Writes the new values with {@link EntryRepository#updateRanking} (only the three
	 * {@code rank_*} columns, so {@code updatedAt} stays: ranking is not an edit) and keeps the entities in step
	 * ({@link Entry#setRanking}). It doesn't check that the round is the session's or store its {@code round_entry} rows;
	 * {@link #submit} does both in the same transaction.
	 *
	 * @param places each entry of the round with its place ({@link #validPlaces}), in any order
	 * @throws IllegalArgumentException if it isn't 5 different entries with valid places, or one of them isn't a live
	 * entry the session may see
	 */
	@Transactional
	public void applyRound(SessionContext ctx, Map<Entry, Integer> places) {
		if (places.size() != ROUND_SIZE) {
			throw new IllegalArgumentException("a submitted round has 5 entries");
		}
		List<Entry> round = new ArrayList<>(places.keySet());
		List<Integer> placeList = round.stream().map(places::get).toList();
		List<RankingState> after = RankingMath.update(states(round), placeList);
		Map<UUID, RankingState> byId = new HashMap<>();
		after.forEach(state -> byId.put(state.id(), state));
		for (Entry entry : round) {
			RankingState state = byId.get(entry.getId());
			if (!entries.updateRanking(ctx, entry.getId(), state.rating(), state.rd(), state.rounds())) {
				throw new IllegalArgumentException("not a live entry the session may see");
			}
			entry.setRanking(state.rating(), state.rd(), state.rounds());
		}
	}

	/**
	 * Stores imported rounds and rebuilds their entries' ratings by replaying them (step 23.6, plan.md → Feature 14
	 * "Export, import and demo"; spec 9 "Editing a submitted result"): in {@code submittedAt} order (rounds with the same
	 * time in the given order), each round one Glicko-1 rating period from the values the previous rounds left
	 * ({@link RankingMath#update}), starting from the entries' current values, which for the import's new entries are the
	 * starting values (1500, 500, 0 rounds). A round has 2 to 5 entries (step 32: a file can carry rounds a permanent
	 * delete shortened), each with its place in competition numbering over the round's size. Every round gets one
	 * {@code round_entry} row per entry under a new round id with its own {@code submitted_at}. The final values are
	 * written once per entry with {@link EntryRepository#updateRanking} (ranking is not an edit: {@code updatedAt} stays)
	 * and kept in step on the entities.
	 * <p>
	 * The entries must be live entries the session may see (the import's just-created ones); they need not be eligible:
	 * a stored round counts whatever happened to its entries since (spec 3.1). Takes the ranking's lock first (step
	 * 30), before the import takes the collections' lock.
	 *
	 * @throws IllegalArgumentException if a round isn't 2 to 5 different entries with valid places, or an entry isn't a
	 * live entry the session may see
	 */
	@Transactional
	public void storeAndReplay(SessionContext ctx, List<PlacedRound> rounds) {
		if (rounds.isEmpty()) {
			return;
		}
		maintenance.lock();
		List<PlacedRound> ordered = new ArrayList<>(rounds);
		ordered.sort(Comparator.comparing(PlacedRound::submittedAt)); // stable: equal times keep the given order
		Map<UUID, Entry> touched = new LinkedHashMap<>();
		Map<UUID, RankingState> states = new HashMap<>();
		for (PlacedRound round : ordered) {
			List<Entry> roundEntriesList = new ArrayList<>(round.places().keySet());
			List<Integer> places = roundEntriesList.stream().map(round.places()::get).toList();
			if (!validPlaces(places)) {
				throw new IllegalArgumentException("not a round: 2 to 5 different entries with valid places");
			}
			List<RankingState> before = new ArrayList<>();
			for (Entry entry : roundEntriesList) {
				touched.putIfAbsent(entry.getId(), entry);
				before.add(states.computeIfAbsent(entry.getId(),
						id -> new RankingState(id, entry.getRankRating(), entry.getRankRd(), entry.getRankRounds())));
			}
			RankingMath.update(before, places).forEach(state -> states.put(state.id(), state));
			UUID roundId = UUID.randomUUID();
			for (int i = 0; i < roundEntriesList.size(); i++) {
				roundEntries.save(new RoundEntry(roundId, roundEntriesList.get(i).getId(), places.get(i),
						round.submittedAt()));
			}
		}
		// the new entries' rows before the rows that point at them and the bulk updates of their values
		entries.flush();
		roundEntries.flush();
		for (Entry entry : touched.values()) {
			RankingState state = states.get(entry.getId());
			if (!entries.updateRanking(ctx, entry.getId(), state.rating(), state.rd(), state.rounds())) {
				throw new IllegalArgumentException("not a live entry the session may see");
			}
			entry.setRanking(state.rating(), state.rd(), state.rounds());
		}
	}

	/**
	 * A permanent delete with the ranking rebuilt after it, in the caller's transaction (step 32, plan.md → Feature 14
	 * "Permanent delete and the rounds"; the trash's Delete permanently and Empty trash). Takes the ranking's lock, runs
	 * {@code delete} (which answers whether it deleted anything; the cascade takes the deleted entries' rows out of
	 * their rounds) and, if it did, rebuilds once:
	 * <ol>
	 * <li>rounds left with fewer than 2 rows are deleted;</li>
	 * <li>every round's places are renumbered to competition numbering over its rows (1, 2, 4, 5 → 1, 2, 3, 4; ties
	 * stay);</li>
	 * <li>every entry starts again from 1500 / 500 / 0 rounds and all rounds are replayed in {@code submitted_at}, then
	 * round id order ({@link RankingMath#update}, the math of a submit); an entry left without rounds is unranked.</li>
	 * </ol>
	 * Global, whichever mode deletes: trashed, hidden and not eligible entries keep their rounds and are rebuilt too
	 * (one shared rating, spec 15.1). Only the {@code rank_*} columns are written, so no {@code updatedAt} moves. It
	 * answers nothing, so a normal session learns nothing about hidden entries from it. The rebuild also cleans rounds a
	 * database holds from before step 32 (a single row left, gaps in the places).
	 *
	 * @param delete the permanent delete; true if it deleted at least one entry
	 */
	@Transactional
	public void permanentDelete(BooleanSupplier delete) {
		maintenance.lock();
		if (delete.getAsBoolean()) {
			rebuild();
		}
	}

	/** The rebuild of {@link #permanentDelete}; the caller holds the ranking's lock. */
	private void rebuild() {
		maintenance.deleteRoundsBelowTwoRows();
		maintenance.renumberPlaces();
		Map<UUID, List<RoundEntry>> byRound = new LinkedHashMap<>();
		for (RoundEntry row : maintenance.allRowsInReplayOrder()) {
			byRound.computeIfAbsent(row.getRoundId(), id -> new ArrayList<>()).add(row);
		}
		Map<UUID, RankingState> states = new LinkedHashMap<>();
		for (List<RoundEntry> round : byRound.values()) {
			List<RankingState> before = round.stream()
				.map(row -> states.getOrDefault(row.getEntryId(), new RankingState(row.getEntryId(),
						RankingMath.START_RATING, RankingMath.START_RD, 0)))
				.toList();
			RankingMath.update(before, round.stream().map(RoundEntry::getPlace).toList())
				.forEach(state -> states.put(state.id(), state));
		}
		maintenance.resetEntriesWithoutRounds();
		for (RankingState state : states.values()) {
			maintenance.writeRanking(state.id(), state.rating(), state.rd(), state.rounds());
		}
	}

	private static List<RankingState> states(List<Entry> pool) {
		return pool.stream()
			.map(entry -> new RankingState(entry.getId(), entry.getRankRating(), entry.getRankRd(),
					entry.getRankRounds()))
			.toList();
	}

}
