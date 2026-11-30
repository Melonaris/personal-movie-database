package com.pmdb.service;

import com.pmdb.model.EntryScore;
import com.pmdb.model.RankingState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/**
 * The ranking's math, ported from the reference implementation of ranking-spec.md (section 13) with the parameters of
 * section 4: picking a round (section 5), the Glicko-1 update with ties (section 6), the build-up check (section 14.1)
 * and the score's percentile, certainty and likely range (sections 8 and 8.1). Pure functions on {@link RankingState} values;
 * {@link RankingService} loads the session's pool and writes the results to the entries.
 */
final class RankingMath {

	/** {@code K}: entries per round. Every picked and submitted round has exactly this many. */
	static final int ROUND_SIZE = 5;

	/**
	 * The fewest entries a <b>stored</b> round may have (step 32): a permanent delete takes an entry's rows out of its
	 * rounds, so a stored round has 2 to {@link #ROUND_SIZE} entries; one with a single entry left is no round (no
	 * duel) and is deleted.
	 */
	static final int MIN_STORED_ROUND_SIZE = 2;

	/** The starting rating (also the column default). */
	static final double START_RATING = 1500;

	/** {@code RD0}: the starting rating deviation (also the column default). */
	static final double START_RD = 500;

	/** An entry leaves the spread phase after this many rounds. */
	static final int SETTLE_AFTER = 1;

	/** New entries per spread round. */
	static final int SPREAD_SEEDS = 2;

	/** Minimum candidate pool size for spread fillers. */
	static final int POOL_MIN = 15;

	/** Settle rounds choose their 4 fillers from this many closest ratings. */
	static final int NEAR = 8;

	/** An entry counts as settled once it has this many rounds. */
	static final int GOOD_ROUNDS = 6;

	/** The certainty never reaches 100 %. */
	static final int MAX_CERTAINTY = 99;

	/** Glicko's {@code q = ln(10) / 400}. */
	static final double Q = Math.log(10) / 400;

	private RankingMath() {
	}

	/** Glicko's {@code g(RD)}: how much an opponent's rating counts, given its uncertainty. */
	static double g(double rd) {
		return 1 / Math.sqrt(1 + 3 * Q * Q * rd * rd / (Math.PI * Math.PI));
	}

	/** Glicko's expected result of an entry rated {@code rating} against an opponent. */
	static double expected(double rating, double opponentRating, double opponentRd) {
		return 1 / (1 + Math.pow(10, -g(opponentRd) * (rating - opponentRating) / 400));
	}

	/**
	 * Whether these are the places of one stored round: 2 to 5 places (step 32: a submitted round has 5, a permanent
	 * delete can shorten it) in competition numbering over their own number (section 6.1), place 1 best, tied entries
	 * share a place and the next place skips accordingly, e.g. 1, 2, 2, 4, 5 or 1, 2, 2, 4. In any order. A submit
	 * checks for exactly 5 places itself.
	 */
	static boolean validPlaces(List<Integer> places) {
		if (places == null || places.size() < MIN_STORED_ROUND_SIZE || places.size() > ROUND_SIZE
				|| places.stream().anyMatch(Objects::isNull)) {
			return false;
		}
		List<Integer> sorted = places.stream().sorted().toList();
		for (Integer place : sorted) {
			if (place != sorted.indexOf(place) + 1) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The places of one round in competition numbering over its own entries (step 32): the places in, sorted best first,
	 * become 1, 2, 3, ... with ties kept (a tie shares the first place of its group, the next place skips). Closes the
	 * gaps a permanent delete left in a round stored before step 32: 1, 2, 4, 5 becomes 1, 2, 3, 4, and 1, 2, 2, 5
	 * becomes 1, 2, 2, 4. Valid places come out unchanged.
	 *
	 * @param sortedPlaces the round's places, ascending
	 * @return the renumbered places, in the same order
	 */
	static List<Integer> competitionPlaces(List<Integer> sortedPlaces) {
		List<Integer> result = new ArrayList<>(sortedPlaces.size());
		for (int i = 0; i < sortedPlaces.size(); i++) {
			boolean tied = i > 0 && sortedPlaces.get(i).equals(sortedPlaces.get(i - 1));
			result.add(tied ? result.get(i - 1) : i + 1);
		}
		return result;
	}

	/**
	 * Applies one stored round (section 6): its order becomes the duels of every pair (10 for 5 entries; a tie counts
	 * 0.5 for each), applied as one Glicko-1 rating period, so every entry's update uses the values from before the
	 * round. No RD growth, no RD floor. A round of 2 to 4 entries (step 32: shortened by a permanent delete) is the
	 * same period over fewer opponents.
	 *
	 * @param round the 2 to 5 entries of the round
	 * @param places the place of each entry, in the same order ({@link #validPlaces})
	 * @return the new values in the same order, each with one more round
	 */
	static List<RankingState> update(List<RankingState> round, List<Integer> places) {
		if (round.size() != places.size() || !validPlaces(places)) {
			throw new IllegalArgumentException(
					"a round has 2 to 5 entries with places in competition numbering from 1");
		}
		if (round.stream().map(RankingState::id).distinct().count() != round.size()) {
			throw new IllegalArgumentException("a round has different entries");
		}
		List<RankingState> after = new ArrayList<>(round.size());
		for (int i = 0; i < round.size(); i++) {
			RankingState entry = round.get(i);
			double d2Inverse = 0;
			double total = 0;
			for (int j = 0; j < round.size(); j++) {
				if (j == i) {
					continue;
				}
				RankingState opponent = round.get(j);
				double gj = g(opponent.rd());
				double expected = expected(entry.rating(), opponent.rating(), opponent.rd());
				int placeI = places.get(i);
				int placeJ = places.get(j);
				double result = placeI < placeJ ? 1 : (placeI > placeJ ? 0 : 0.5);
				d2Inverse += Q * Q * gj * gj * expected * (1 - expected);
				total += gj * (result - expected);
			}
			double denominator = 1 / (entry.rd() * entry.rd()) + d2Inverse;
			after.add(new RankingState(entry.id(), entry.rating() + Q / denominator * total,
					Math.sqrt(1 / denominator), entry.rounds() + 1));
		}
		return after;
	}

	/**
	 * Picks the 5 entries of the next round (section 5; {@code pick_round} of section 13). One random number per entry
	 * breaks every tie.
	 * <ul>
	 * <li>An {@code include} entry with rounds is the seed of a settle round.</li>
	 * <li>Otherwise, while some entry has 0 rounds: a spread round, the {@code include} entry (if any) as the first
	 * seed, then up to 2 seeds in all from the new entries, and fillers from across the rating order taken from the
	 * least-compared entries.</li>
	 * <li>Otherwise a settle round around the entry with the fewest rounds.</li>
	 * </ul>
	 *
	 * @param pool the eligible entries (at least 5)
	 * @param include an entry that must be in the round, or null; an id that isn't in the pool is ignored
	 * @return the 5 entries, seeds first (shuffle them for display, section 5.3)
	 */
	static List<RankingState> pickRound(List<RankingState> pool, RandomGenerator random, UUID include) {
		if (pool.size() < ROUND_SIZE) {
			throw new IllegalArgumentException("need at least 5 entries");
		}
		Map<UUID, Double> tie = new HashMap<>();
		for (RankingState entry : pool) {
			tie.put(entry.id(), random.nextDouble());
		}
		Comparator<RankingState> byRounds = Comparator.comparingInt(RankingState::rounds)
			.thenComparing(entry -> tie.get(entry.id()));
		RankingState forced = include == null ? null
				: pool.stream().filter(entry -> entry.id().equals(include)).findFirst().orElse(null);

		if (forced != null && forced.rounds() >= SETTLE_AFTER) {
			return settleRound(pool, forced, tie);
		}
		List<RankingState> fresh = new ArrayList<>(
				pool.stream().filter(entry -> entry.rounds() < SETTLE_AFTER).sorted(byRounds).toList());
		if (forced != null) {
			fresh.removeIf(entry -> entry.id().equals(forced.id()));
			fresh.addFirst(forced);
		}
		if (fresh.isEmpty()) {
			return settleRound(pool, pool.stream().min(byRounds).orElseThrow(), tie);
		}
		return spreadRound(pool, fresh.subList(0, Math.min(SPREAD_SEEDS, fresh.size())), byRounds, tie);
	}

	/** Section 5.1: the seeds, plus fillers spread across the rating order, chosen from the least-compared entries. */
	private static List<RankingState> spreadRound(List<RankingState> pool, List<RankingState> seeds,
			Comparator<RankingState> byRounds, Map<UUID, Double> tie) {
		int need = ROUND_SIZE - seeds.size();
		Set<UUID> seedIds = new HashSet<>();
		seeds.forEach(seed -> seedIds.add(seed.id()));

		List<RankingState> order = pool.stream()
			.sorted(Comparator.comparingDouble(RankingState::rating).thenComparing(entry -> tie.get(entry.id())))
			.toList();
		Map<UUID, Integer> position = new HashMap<>();
		for (int i = 0; i < order.size(); i++) {
			position.put(order.get(i).id(), i);
		}
		int n = order.size();

		List<RankingState> candidates = pool.stream()
			.filter(entry -> !seedIds.contains(entry.id()))
			.sorted(byRounds)
			.limit(Math.max(POOL_MIN, 3L * need))
			.toList();
		List<RankingState> round = new ArrayList<>(seeds);
		Set<UUID> picked = new HashSet<>(seedIds);
		for (int i = 0; i < need; i++) {
			double target = (n - 1) * (i + 0.5) / need;
			RankingState best = null;
			double bestDistance = Double.POSITIVE_INFINITY;
			for (RankingState candidate : candidates) { // the first closest one, like Python's min
				double distance = Math.abs(position.get(candidate.id()) - target);
				if (!picked.contains(candidate.id()) && distance < bestDistance) {
					best = candidate;
					bestDistance = distance;
				}
			}
			round.add(best);
			picked.add(best.id());
		}
		return round;
	}

	/**
	 * Section 5.2: the seed plus, of the 8 entries with ratings closest to it, the 4 with the fewest rounds (ties by
	 * smaller rating distance, then randomly).
	 */
	private static List<RankingState> settleRound(List<RankingState> pool, RankingState seed, Map<UUID, Double> tie) {
		Comparator<RankingState> byDistance = Comparator
			.comparingDouble((RankingState entry) -> Math.abs(entry.rating() - seed.rating()))
			.thenComparing(entry -> tie.get(entry.id()));
		List<RankingState> near = pool.stream()
			.filter(entry -> !entry.id().equals(seed.id()))
			.sorted(byDistance)
			.limit(NEAR)
			.toList();
		List<RankingState> round = new ArrayList<>();
		round.add(seed);
		near.stream()
			.sorted(Comparator.comparingInt(RankingState::rounds).thenComparing(byDistance))
			.limit(ROUND_SIZE - 1)
			.forEach(round::add);
		return round;
	}

	/** Build-up (section 14.1): at least 5 entries, and one of them below 6 rounds. */
	static boolean needsRounds(List<RankingState> pool) {
		return pool.size() >= ROUND_SIZE && pool.stream().anyMatch(entry -> entry.rounds() < GOOD_ROUNDS);
	}

	/**
	 * The score of a rating against a comparison set (section 8): 10 times the average win chance; 5.0 against an empty
	 * set. Since 2026-11-30 not shown as it is: divided by 10 it is the percentile the score curve maps onto 1 to 10.
	 */
	static double scoreAt(double rating, List<RankingState> others) {
		if (others.isEmpty()) {
			return 5.0;
		}
		double sum = 0;
		for (RankingState other : others) {
			sum += 1 / (1 + Math.pow(10, -(rating - other.rating()) / 400));
		}
		return 10 * sum / others.size();
	}

	/** Section 8.1: {@code round(100 × (1 − RD / 500))}, capped at 99 (and never below 0). */
	static int certainty(double rd) {
		long percent = (long) Math.rint(100 * (1 - rd / START_RD)); // rint rounds half to even, like Python's round
		return (int) Math.max(0, Math.min(MAX_CERTAINTY, percent));
	}

	/**
	 * Score, certainty and likely range of every ranked entry of the pool (sections 8 and 8.1), each compared against
	 * the other ranked entries of the pool. Unranked entries get nothing and count for nothing. The score and the likely
	 * range's ends are the percentile ({@link #scoreAt} / 10) put through {@code curve} (the app's {@link ScoreCurve}).
	 */
	static Map<UUID, EntryScore> scores(List<RankingState> pool, DoubleUnaryOperator curve) {
		return scores(pool, id -> true, curve);
	}

	/**
	 * {@link #scores(List, DoubleUnaryOperator)} of only the ranked entries {@code wanted} accepts (a page of the list
	 * needs a few, each still compared against every other ranked entry of the pool).
	 */
	static Map<UUID, EntryScore> scores(List<RankingState> pool, Predicate<UUID> wanted, DoubleUnaryOperator curve) {
		List<RankingState> ranked = pool.stream().filter(RankingState::ranked).toList();
		Map<UUID, EntryScore> scores = new LinkedHashMap<>();
		for (RankingState entry : ranked) {
			if (!wanted.test(entry.id())) {
				continue;
			}
			List<RankingState> others = ranked.stream().filter(other -> !other.id().equals(entry.id())).toList();
			scores.put(entry.id(),
					new EntryScore(curve.applyAsDouble(scoreAt(entry.rating(), others) / 10), certainty(entry.rd()),
							curve.applyAsDouble(scoreAt(entry.rating() - entry.rd(), others) / 10),
							curve.applyAsDouble(scoreAt(entry.rating() + entry.rd(), others) / 10)));
		}
		return scores;
	}

}
