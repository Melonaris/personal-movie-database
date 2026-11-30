package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.pmdb.model.EntryScore;
import com.pmdb.model.RankingState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleUnaryOperator;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The ranking math against ranking-spec.md: the Glicko-1 update with the test vectors of section 6 (to one decimal),
 * picking (section 5, with a seeded {@link Random}), the build-up check (14.1), and score, certainty and likely range
 * (section 8, 8.1).
 */
class RankingMathTest {

	private static RankingState state(double rating, double rd, int rounds) {
		return new RankingState(UUID.randomUUID(), rating, rd, rounds);
	}

	private static RankingState fresh() {
		return state(1500, 500, 0);
	}

	private static List<RankingState> fiveNew() {
		return IntStream.range(0, 5).mapToObj(i -> fresh()).toList();
	}

	private static void assertValues(RankingState actual, double rating, double rd, int rounds) {
		assertThat(actual.rating()).isCloseTo(rating, within(0.05));
		assertThat(actual.rd()).isCloseTo(rd, within(0.05));
		assertThat(actual.rounds()).isEqualTo(rounds);
	}

	// Section 6: the Glicko-1 update

	@Test
	void vector1FiveNewEntriesInOrder() {
		List<RankingState> round = fiveNew();
		List<RankingState> after = RankingMath.update(round, List.of(1, 2, 3, 4, 5));
		assertValues(after.get(0), 1957.4, 273.0, 1);
		assertValues(after.get(1), 1728.7, 273.0, 1);
		assertValues(after.get(2), 1500.0, 273.0, 1);
		assertValues(after.get(3), 1271.3, 273.0, 1);
		assertValues(after.get(4), 1042.6, 273.0, 1);
		assertThat(after).extracting(RankingState::id).containsExactlyElementsOf(round.stream().map(RankingState::id).toList());
	}

	@Test
	void vector2MixedEntries() {
		List<RankingState> round = List.of(state(1500, 500, 0), state(1700, 120, 7), state(1650, 150, 4),
				state(1400, 90, 9), state(1300, 200, 2));
		List<RankingState> after = RankingMath.update(round, List.of(1, 2, 3, 4, 5));
		assertValues(after.get(0), 1903.1, 192.0, 1);
		assertValues(after.get(1), 1720.8, 108.5, 8);
		assertValues(after.get(2), 1611.9, 127.2, 5);
		assertValues(after.get(3), 1389.6, 84.6, 10);
		assertValues(after.get(4), 1190.9, 157.7, 3);
	}

	@Test
	void vector3ATie() {
		List<RankingState> after = RankingMath.update(fiveNew(), List.of(1, 2, 2, 4, 5));
		assertValues(after.get(0), 1957.4, 273.0, 1);
		assertValues(after.get(1), 1614.4, 273.0, 1);
		assertValues(after.get(2), 1614.4, 273.0, 1);
		assertValues(after.get(3), 1271.3, 273.0, 1);
		assertValues(after.get(4), 1042.6, 273.0, 1);
		assertThat(after.get(1).rating()).isEqualTo(after.get(2).rating());
	}

	@Test
	void placesMayComeInAnyOrder() {
		List<RankingState> round = fiveNew();
		List<RankingState> after = RankingMath.update(round, List.of(5, 3, 1, 4, 2));
		assertValues(after.get(2), 1957.4, 273.0, 1);
		assertValues(after.get(4), 1728.7, 273.0, 1);
		assertValues(after.get(1), 1500.0, 273.0, 1);
		assertValues(after.get(3), 1271.3, 273.0, 1);
		assertValues(after.get(0), 1042.6, 273.0, 1);
	}

	@Test
	void allTiedKeepsTheRatingsAndStillShrinksTheRd() {
		for (RankingState entry : RankingMath.update(fiveNew(), List.of(1, 1, 1, 1, 1))) {
			assertValues(entry, 1500.0, 273.0, 1);
		}
	}

	@Test
	void placesFollowCompetitionNumbering() {
		assertThat(RankingMath.validPlaces(List.of(1, 2, 3, 4, 5))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(4, 2, 1, 2, 5))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(1, 1, 1, 1, 1))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(1, 1, 3, 3, 5))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(1, 2, 2, 3, 4))).isFalse(); // dense, not competition numbering
		assertThat(RankingMath.validPlaces(List.of(1, 2, 3, 4, 6))).isFalse();
		assertThat(RankingMath.validPlaces(List.of(0, 2, 3, 4, 5))).isFalse();
		assertThat(RankingMath.validPlaces(List.of(2, 2, 3, 4, 5))).isFalse();
		assertThat(RankingMath.validPlaces(List.of(1, 2, 3, 4, 5, 6))).isFalse();
		assertThat(RankingMath.validPlaces(Arrays.asList(1, 2, null, 4, 5))).isFalse();
		assertThat(RankingMath.validPlaces(null)).isFalse();
	}

	/**
	 * Step 32: a stored round may have 2 to 5 entries (a permanent delete shortens one); its places are competition
	 * numbering over its own size, ties kept. One entry and more than 5 are no round.
	 */
	@Test
	void storedRoundsOfTwoToFourEntriesFollowCompetitionNumberingOverTheirSize() {
		assertThat(RankingMath.validPlaces(List.of(1, 2, 3, 4))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(1, 2, 2, 4))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(4, 1, 1, 1))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(3, 1, 2))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(1, 1, 3))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(2, 1))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(1, 1))).isTrue();
		assertThat(RankingMath.validPlaces(List.of(1, 2, 4, 5))).as("a gap left by a deleted entry").isFalse();
		assertThat(RankingMath.validPlaces(List.of(1, 2, 2, 3))).as("dense numbering").isFalse();
		assertThat(RankingMath.validPlaces(List.of(1, 2, 3, 5))).isFalse();
		assertThat(RankingMath.validPlaces(List.of(1, 3))).isFalse();
		assertThat(RankingMath.validPlaces(List.of(2, 2))).isFalse();
		assertThat(RankingMath.validPlaces(List.of(1))).as("one entry is no round").isFalse();
		assertThat(RankingMath.validPlaces(List.of())).isFalse();
	}

	/** Step 32: the export closes the gaps of a legacy round (sorted places in, competition numbering out, ties kept). */
	@Test
	void competitionPlacesCloseGapsAndKeepTies() {
		assertThat(RankingMath.competitionPlaces(List.of(1, 2, 4, 5))).containsExactly(1, 2, 3, 4);
		assertThat(RankingMath.competitionPlaces(List.of(1, 2, 2, 5))).containsExactly(1, 2, 2, 4);
		assertThat(RankingMath.competitionPlaces(List.of(2, 3, 4, 5))).containsExactly(1, 2, 3, 4);
		assertThat(RankingMath.competitionPlaces(List.of(3, 3, 5))).containsExactly(1, 1, 3);
		assertThat(RankingMath.competitionPlaces(List.of(1, 2, 2, 4, 5))).containsExactly(1, 2, 2, 4, 5);
		assertThat(RankingMath.competitionPlaces(List.of(1, 1, 1, 1))).containsExactly(1, 1, 1, 1);
		assertThat(RankingMath.validPlaces(RankingMath.competitionPlaces(List.of(2, 4, 4, 5)))).isTrue();
	}

	/**
	 * Step 32: the update of a shorter round is the same Glicko-1 rating period over its 1 to 4 opponents. Two new
	 * entries, A above B (by hand: g(500) = 0.53314, E = 0.5, 1/RD'^2 = 1/500^2 + q^2 g^2 / 4): A 1741.5 ± 396.7, B
	 * the mirror image; tied, both stay at 1500.
	 */
	@Test
	void shorterRoundsUpdateLikeAFullOne() {
		List<RankingState> two = List.of(fresh(), fresh());
		List<RankingState> after = RankingMath.update(two, List.of(1, 2));
		assertValues(after.get(0), 1741.5, 396.7, 1);
		assertValues(after.get(1), 1258.5, 396.7, 1);
		for (RankingState entry : RankingMath.update(two, List.of(1, 1))) {
			assertValues(entry, 1500.0, 396.7, 1);
		}
		// four entries with a tie: the tied pair ends exactly between, the order holds, the sum stays (all start equal)
		List<RankingState> four = IntStream.range(0, 4).mapToObj(i -> fresh()).toList();
		List<RankingState> tied = RankingMath.update(four, List.of(1, 2, 2, 4));
		assertThat(tied.get(1).rating()).isEqualTo(tied.get(2).rating());
		assertThat(tied.get(0).rating()).isGreaterThan(tied.get(1).rating());
		assertThat(tied.get(2).rating()).isGreaterThan(tied.get(3).rating());
		assertThat(tied.stream().mapToDouble(RankingState::rating).sum()).isCloseTo(6000, within(1e-6));
		assertThat(tied).allMatch(entry -> entry.rounds() == 1 && entry.rd() < 500);
		// a shorter round moves less than a full one: fewer duels
		assertThat(RankingMath.update(fiveNew(), List.of(1, 2, 3, 4, 5)).getFirst().rating())
			.isGreaterThan(RankingMath.update(four, List.of(1, 2, 3, 4)).getFirst().rating());
	}

	@Test
	void updateRefusesABadRound() {
		RankingState one = fresh();
		assertThatThrownBy(() -> RankingMath.update(fiveNew(), List.of(1, 2, 2, 3, 4)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> RankingMath.update(fiveNew().subList(0, 4), List.of(1, 2, 3, 4, 5)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> RankingMath.update(List.of(one, one, fresh(), fresh(), fresh()), List.of(1, 2, 3, 4, 5)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> RankingMath.update(List.of(fresh()), List.of(1)))
			.as("one entry is no round")
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> RankingMath.update(List.of(one, one), List.of(1, 2)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> RankingMath.update(fiveNew().subList(0, 4), List.of(1, 2, 4, 5)))
			.as("a gap")
			.isInstanceOf(IllegalArgumentException.class);
	}

	// Section 8: score, certainty, likely range

	/** The default score curve (median 6.5, spread 0.8; plan.md → Feature 14 "Score"). */
	private static final DoubleUnaryOperator CURVE = p -> ScoreCurve.score(p, 6.5, 0.8);

	/** The spec's own section 8 value: the percentile times 10, without the curve. */
	private static final DoubleUnaryOperator PERCENT = p -> 10 * p;

	private static List<RankingState> specExample() {
		return List.of(state(1900, 100, 3), state(1700, 100, 3), state(1500, 100, 3), state(1300, 100, 3),
				state(1100, 100, 3));
	}

	@Test
	void thePercentileIsTheSpecsScore() {
		List<RankingState> pool = specExample();
		Map<UUID, EntryScore> scores = RankingMath.scores(pool, id -> true, PERCENT);
		double[] expected = { 9.07, 7.20, 5.00, 2.80, 0.93 };
		for (int i = 0; i < pool.size(); i++) {
			assertThat(scores.get(pool.get(i).id()).score()).isCloseTo(expected[i], within(0.005));
		}
	}

	@Test
	void scoreExampleOfTheSpecThroughTheCurve() {
		// the spec's example (percentiles 0.907 / 0.720 / 0.5 / 0.280 / 0.093) on the default curve; references and
		// likely ranges (RD 100) from Python's statistics.NormalDist
		List<RankingState> pool = specExample();
		Map<UUID, EntryScore> scores = RankingMath.scores(pool, CURVE);
		double[][] expected = { { 9.023059181907714, 8.692812633043314, 9.271462180787028 },
				{ 7.883052359328939, 7.440032151069301, 8.271343868053123 }, { 6.5, 5.971318899461236, 7.001153772932222 },
				{ 4.884862469539156, 4.329140410074857, 5.458221882749284 },
				{ 3.080590398050514, 2.6078023943641977, 3.66021400551904 } };
		for (int i = 0; i < pool.size(); i++) {
			EntryScore score = scores.get(pool.get(i).id());
			assertThat(score.score()).isCloseTo(expected[i][0], within(1e-9));
			assertThat(score.low()).isCloseTo(expected[i][1], within(1e-9));
			assertThat(score.high()).isCloseTo(expected[i][2], within(1e-9));
			assertThat(score.certainty()).isEqualTo(80);
		}
		assertThat(scores.get(pool.get(0).id()).score()).isCloseTo(9.02, within(0.005));
		assertThat(scores.get(pool.get(4).id()).score()).isCloseTo(3.08, within(0.005));
	}

	@Test
	void theCurveKeepsTheRatingOrder() {
		List<RankingState> pool = new ArrayList<>();
		for (int i = 0; i < 40; i++) {
			pool.add(state(800 + i * 37.5, 60 + i, 7));
		}
		Map<UUID, EntryScore> scores = RankingMath.scores(pool, CURVE);
		for (int i = 1; i < pool.size(); i++) {
			assertThat(scores.get(pool.get(i).id()).score()).isGreaterThan(scores.get(pool.get(i - 1).id()).score());
		}
		scores.values().forEach(score -> assertThat(score.score()).isGreaterThan(1.0).isLessThan(10.0));
	}

	@Test
	void unrankedEntriesGetNoScoreAndDontCount() {
		List<RankingState> ranked = specExample();
		List<RankingState> pool = new ArrayList<>(ranked);
		RankingState unranked = fresh();
		RankingState strongUnranked = state(3000, 500, 0);
		pool.add(unranked);
		pool.add(strongUnranked);
		Map<UUID, EntryScore> scores = RankingMath.scores(pool, CURVE);
		assertThat(scores).doesNotContainKeys(unranked.id(), strongUnranked.id());
		assertThat(scores).isEqualTo(RankingMath.scores(ranked, CURVE));
	}

	@Test
	void aLoneRankedEntryScoresTheMedian() {
		RankingState only = state(1800, 273, 1);
		EntryScore score = RankingMath.scores(List.of(only, fresh()), CURVE).get(only.id());
		assertThat(score.score()).isCloseTo(6.5, within(1e-12));
		assertThat(score.low()).isCloseTo(6.5, within(1e-12));
		assertThat(score.high()).isCloseTo(6.5, within(1e-12));
	}

	@Test
	void theLikelyRangeIsTheScoreAtRatingMinusAndPlusRd() {
		RankingState entry = state(1500, 200, 2);
		List<RankingState> others = List.of(state(1900, 100, 3), state(1700, 100, 3), state(1300, 100, 3),
				state(1100, 100, 3));
		List<RankingState> pool = new ArrayList<>(others);
		pool.add(entry);
		EntryScore score = RankingMath.scores(pool, CURVE).get(entry.id());
		assertThat(score.score()).isCloseTo(6.5, within(1e-9));
		assertThat(score.low()).isEqualTo(CURVE.applyAsDouble(RankingMath.scoreAt(1300, others) / 10));
		assertThat(score.high()).isEqualTo(CURVE.applyAsDouble(RankingMath.scoreAt(1700, others) / 10));
		assertThat(score.low()).isLessThan(score.score());
		assertThat(score.high()).isGreaterThan(score.score());
		assertThat(score.certainty()).isEqualTo(60);
	}

	@Test
	void certaintyFollowsTheRdAndStopsAt99() {
		assertThat(RankingMath.certainty(500)).isZero();
		assertThat(RankingMath.certainty(273)).isEqualTo(45);
		assertThat(RankingMath.certainty(176)).isEqualTo(65);
		assertThat(RankingMath.certainty(83)).isEqualTo(83);
		assertThat(RankingMath.certainty(61)).isEqualTo(88);
		assertThat(RankingMath.certainty(5)).isEqualTo(99);
		assertThat(RankingMath.certainty(0)).isEqualTo(99);
	}

	// Section 14.1: the build-up check

	@Test
	void needsRoundsWhileSomeEntryIsBelowSixRounds() {
		List<RankingState> settled = IntStream.range(0, 5).mapToObj(i -> state(1500, 80, 6)).toList();
		assertThat(RankingMath.needsRounds(settled)).isFalse();
		List<RankingState> oneBehind = new ArrayList<>(settled);
		oneBehind.set(2, state(1500, 90, 5));
		assertThat(RankingMath.needsRounds(oneBehind)).isTrue();
		assertThat(RankingMath.needsRounds(fiveNew())).isTrue();
		assertThat(RankingMath.needsRounds(fiveNew().subList(0, 4))).isFalse(); // fewer than 5: no rounds at all
		assertThat(RankingMath.needsRounds(List.of())).isFalse();
	}

	// Section 5: picking

	@Test
	void pickingNeedsFiveEntries() {
		assertThatThrownBy(() -> RankingMath.pickRound(fiveNew().subList(0, 4), new Random(1), null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(RankingMath.pickRound(fiveNew(), new Random(1), null)).hasSize(5);
	}

	@Test
	void aSpreadRoundSeedsTwoNewEntriesAndSpreadsTheFillersAcrossTheList() {
		// 12 ranked entries 1050, 1150, ... 2150 plus 2 new ones at 1500: rating order positions 0-4 are 1050-1450,
		// 5 and 6 the new ones, 7-13 are 1550-2150. Targets for 3 fillers: 2.17, 6.5, 10.83 → 1250, 1550, 1950.
		List<RankingState> ranked = IntStream.range(0, 12).mapToObj(i -> state(1050 + 100 * i, 200, 2)).toList();
		RankingState newA = fresh();
		RankingState newB = fresh();
		List<RankingState> pool = new ArrayList<>(ranked);
		pool.add(newA);
		pool.add(newB);
		for (long seed = 0; seed < 20; seed++) {
			List<RankingState> round = RankingMath.pickRound(pool, new Random(seed), null);
			assertThat(round.subList(0, 2)).containsExactlyInAnyOrder(newA, newB);
			assertThat(round.subList(2, 5)).extracting(RankingState::rating).containsExactly(1250.0, 1550.0, 1950.0);
		}
	}

	@Test
	void aSpreadRoundTakesAtMostTwoSeedsAndFillsUpWithOneNewEntry() {
		List<RankingState> pool = new ArrayList<>();
		IntStream.range(0, 10).forEach(i -> pool.add(state(1100 + 80 * i, 200, 2)));
		List<RankingState> fresh = IntStream.range(0, 4).mapToObj(i -> fresh()).toList();
		pool.addAll(fresh);
		List<RankingState> round = RankingMath.pickRound(pool, new Random(7), null);
		assertThat(round).doesNotHaveDuplicates().hasSize(5);
		assertThat(round.subList(0, 2)).allMatch(entry -> entry.rounds() == 0);

		RankingState onlyNew = fresh();
		List<RankingState> oneNew = new ArrayList<>(pool.subList(0, 10));
		oneNew.add(onlyNew);
		round = RankingMath.pickRound(oneNew, new Random(7), null);
		assertThat(round.getFirst()).isEqualTo(onlyNew);
		assertThat(round.subList(1, 5)).doesNotContain(onlyNew).hasSize(4).doesNotHaveDuplicates();
	}

	@Test
	void spreadFillersComeFromTheLeastComparedEntries() {
		// 15 entries with 1 round in the middle of the list, 10 with 9 rounds at both ends: the pool of 15 candidates
		// holds only the 1-round entries, so no 9-round entry is picked even though the targets lie at the ends.
		List<RankingState> pool = new ArrayList<>();
		IntStream.range(0, 15).forEach(i -> pool.add(state(1400 + 10 * i, 300, 1)));
		IntStream.range(0, 5).forEach(i -> pool.add(state(900 + 10 * i, 80, 9)));
		IntStream.range(0, 5).forEach(i -> pool.add(state(2100 + 10 * i, 80, 9)));
		pool.add(fresh());
		for (long seed = 0; seed < 20; seed++) {
			List<RankingState> round = RankingMath.pickRound(pool, new Random(seed), null);
			assertThat(round.getFirst().rounds()).isZero();
			assertThat(round.subList(1, 5)).allMatch(entry -> entry.rounds() == 1);
		}
	}

	@Test
	void aSettleRoundTakesTheFewestRoundsSeedAndItsCloseNeighboursWithFewestRounds() {
		RankingState seed = state(1500, 120, 1);
		List<RankingState> pool = new ArrayList<>(List.of(seed));
		for (int d : new int[] { 10, 20, 30 }) {
			pool.add(state(1500 - d, 120, 3));
			pool.add(state(1500 + d, 120, 3));
		}
		RankingState closeWithFewRounds = state(1460, 120, 2); // distance 40, but only 2 rounds
		pool.add(closeWithFewRounds);
		pool.add(state(1540, 120, 3));
		pool.add(state(1450, 120, 3)); // distance 50: outside the 8 closest
		pool.add(state(1550, 120, 3));
		pool.add(state(2000, 120, 2)); // few rounds, but far away
		pool.add(state(1000, 120, 2));
		for (long s = 0; s < 20; s++) {
			List<RankingState> round = RankingMath.pickRound(pool, new Random(s), null);
			assertThat(round.getFirst()).isEqualTo(seed);
			assertThat(round.get(1)).isEqualTo(closeWithFewRounds);
			assertThat(round.subList(2, 4)).extracting(RankingState::rating).containsExactlyInAnyOrder(1490.0, 1510.0);
			assertThat(round.get(4).rating()).isIn(1480.0, 1520.0);
		}
	}

	@Test
	void theSettleSeedIsChosenRandomlyAmongTheFewestRounds() {
		List<RankingState> pool = IntStream.range(0, 12).mapToObj(i -> state(1000 + 50 * i, 150, i < 3 ? 2 : 4))
			.toList();
		Set<RankingState> seeds = new HashSet<>();
		for (long s = 0; s < 40; s++) {
			RankingState first = RankingMath.pickRound(pool, new Random(s), null).getFirst();
			assertThat(first.rounds()).isEqualTo(2);
			seeds.add(first);
		}
		assertThat(seeds).hasSize(3);
	}

	@Test
	void anIncludedNewEntryIsTheFirstSeed() {
		List<RankingState> pool = new ArrayList<>();
		IntStream.range(0, 10).forEach(i -> pool.add(state(1100 + 80 * i, 200, 2)));
		IntStream.range(0, 3).forEach(i -> pool.add(fresh()));
		RankingState included = fresh();
		pool.add(included);
		for (long s = 0; s < 20; s++) {
			List<RankingState> round = RankingMath.pickRound(pool, new Random(s), included.id());
			assertThat(round.getFirst()).isEqualTo(included);
			assertThat(round.get(1).rounds()).isZero();
			assertThat(round).doesNotHaveDuplicates();
		}
	}

	@Test
	void anIncludedRankedEntryIsTheSettleSeedEvenWhileOthersAreNew() {
		List<RankingState> pool = new ArrayList<>();
		IntStream.range(0, 10).forEach(i -> pool.add(state(1100 + 80 * i, 200, 2)));
		pool.add(fresh());
		RankingState included = pool.get(9); // 1820, the top of the list
		for (long s = 0; s < 20; s++) {
			List<RankingState> round = RankingMath.pickRound(pool, new Random(s), included.id());
			assertThat(round.getFirst()).isEqualTo(included);
			// a settle round: the 4 fillers come from the 8 closest ratings (the new one at 1500 is one of them)
			assertThat(round.subList(1, 5)).allMatch(entry -> Math.abs(entry.rating() - 1820) <= 8 * 80);
		}
	}

	@Test
	void anIncludeOutsideThePoolIsIgnored() {
		List<RankingState> pool = IntStream.range(0, 12).mapToObj(i -> state(1000 + 50 * i, 150, 3)).toList();
		assertThat(RankingMath.pickRound(pool, new Random(3), UUID.randomUUID()))
			.isEqualTo(RankingMath.pickRound(pool, new Random(3), null));
	}

	@Test
	void theSameSeedGivesTheSamePick() {
		List<RankingState> pool = new ArrayList<>();
		IntStream.range(0, 30).forEach(i -> pool.add(state(1000 + 37 * i, 150, i % 4)));
		assertThat(RankingMath.pickRound(pool, new Random(42), null))
			.isEqualTo(RankingMath.pickRound(pool, new Random(42), null));
	}

	@Test
	void roundsOfAPerfectJudgeRecoverTheTrueOrder() {
		// 30 entries with a true order; every round is ordered correctly. After 6 rounds per entry on average (36
		// rounds) the rating order should be close to the true one, and round counts close together (spec 5.4).
		Random random = new Random(2026);
		Map<UUID, Integer> truth = new HashMap<>();
		List<RankingState> pool = new ArrayList<>();
		for (int i = 0; i < 30; i++) {
			RankingState entry = fresh();
			truth.put(entry.id(), i);
			pool.add(entry);
		}
		for (int r = 0; r < 36; r++) {
			List<RankingState> round = RankingMath.pickRound(pool, random, null);
			List<Integer> places = round.stream()
				.map(entry -> 1 + (int) round.stream().filter(o -> truth.get(o.id()) > truth.get(entry.id())).count())
				.toList();
			for (RankingState updated : RankingMath.update(round, places)) {
				pool.replaceAll(entry -> entry.id().equals(updated.id()) ? updated : entry);
			}
		}
		List<RankingState> byRating = pool.stream().sorted(Comparator.comparingDouble(RankingState::rating)).toList();
		double sumSquares = 0;
		for (int i = 0; i < byRating.size(); i++) {
			int diff = i - truth.get(byRating.get(i).id());
			sumSquares += diff * diff;
		}
		int n = pool.size();
		double spearman = 1 - 6 * sumSquares / (n * ((double) n * n - 1));
		assertThat(spearman).isGreaterThan(0.95);
		IntSummaryStatistics rounds = pool.stream().mapToInt(RankingState::rounds).summaryStatistics();
		assertThat(rounds.getMin()).isGreaterThanOrEqualTo(1);
		assertThat(rounds.getMax() - rounds.getMin()).isLessThanOrEqualTo(3);
	}

}
