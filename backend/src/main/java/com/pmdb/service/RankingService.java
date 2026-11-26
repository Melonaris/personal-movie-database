package com.pmdb.service;

import com.pmdb.model.EntryScore;
import com.pmdb.model.RankingScores;
import com.pmdb.model.RankingState;
import com.pmdb.model.RankingStatus;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.repository.EntryRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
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
 */
@Service
@Transactional(readOnly = true)
public class RankingService {

	/** Entries per round; with fewer eligible entries there is no round. */
	public static final int ROUND_SIZE = RankingMath.ROUND_SIZE;

	private final EntryRepository entries;

	private final Random random = new Random();

	public RankingService(EntryRepository entries) {
		this.entries = entries;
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
	 * ranked eligible entries the session can see (spec 8, 15.2), plus the ids of its unranked eligible entries.
	 */
	public RankingScores scores(SessionContext ctx) {
		List<RankingState> pool = states(entries.findEligibleForRanking(ctx));
		Set<UUID> unranked = pool.stream()
			.filter(state -> !state.ranked())
			.map(RankingState::id)
			.collect(Collectors.toSet());
		return new RankingScores(RankingMath.scores(pool), unranked);
	}

	/**
	 * Whether these are the places of a round (spec 6.1): 5 places, place 1 best, in competition numbering (tied
	 * entries share a place and the next place skips: 1, 2, 2, 4, 5), in any order.
	 */
	public static boolean validPlaces(List<Integer> places) {
		return RankingMath.validPlaces(places);
	}

	/**
	 * Applies a submitted round to its 5 entries (spec 6: one Glicko-1 rating period from the values before the round;
	 * ties count half), through {@link Entry#setRanking}. It only changes the entities; the caller checks that the
	 * round is the session's, stores its {@code round_entry} rows and saves the entries in the same transaction.
	 *
	 * @param places each entry of the round with its place ({@link #validPlaces}), in any order
	 * @throws IllegalArgumentException if it isn't 5 different entries with valid places
	 */
	@Transactional
	public void applyRound(Map<Entry, Integer> places) {
		List<Entry> round = new ArrayList<>(places.keySet());
		List<Integer> placeList = round.stream().map(places::get).toList();
		List<RankingState> after = RankingMath.update(states(round), placeList);
		Map<UUID, RankingState> byId = new HashMap<>();
		after.forEach(state -> byId.put(state.id(), state));
		for (Entry entry : round) {
			RankingState state = byId.get(entry.getId());
			entry.setRanking(state.rating(), state.rd(), state.rounds());
		}
	}

	private static List<RankingState> states(List<Entry> pool) {
		return pool.stream()
			.map(entry -> new RankingState(entry.getId(), entry.getRankRating(), entry.getRankRd(),
					entry.getRankRounds()))
			.toList();
	}

}
