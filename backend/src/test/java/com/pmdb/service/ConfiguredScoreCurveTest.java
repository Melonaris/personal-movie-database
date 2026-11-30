package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.RankingScores;
import com.pmdb.model.SessionContext;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * A configured score curve reaches the scores (plan.md → Feature 14 "Score"): with {@code APP_RANKING_SCORE_MEDIAN=5.5}
 * and {@code APP_RANKING_SCORE_SPREAD=1.2} (set as the env variables application.yml reads) the middle of the list
 * scores 5.5 and the rest follows that curve.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "APP_RANKING_SCORE_MEDIAN=5.5", "APP_RANKING_SCORE_SPREAD=1.2" })
@Transactional
class ConfiguredScoreCurveTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RankingService ranking;

	@Autowired
	ScoreCurve curve;

	@BeforeEach
	void emptyLibrary() {
		jdbc.update("delete from entry");
	}

	private UUID eligible(double rating) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, rank_rating, rank_rd, rank_rounds)"
				+ " values (?, 'MOVIE', ?, ?, 100, 3)", id, "Ranked " + id, rating);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')", UUID.randomUUID(),
				id);
		return id;
	}

	@Test
	void theConfiguredMedianAndSpreadShapeTheScores() {
		assertThat(curve.median()).isEqualTo(5.5);
		assertThat(curve.spread()).isEqualTo(1.2);
		List<UUID> ids = new ArrayList<>();
		for (double rating : new double[] { 1900, 1700, 1500, 1300, 1100 }) {
			ids.add(eligible(rating));
		}
		RankingScores scores = ranking.scores(SessionContext.NORMAL);
		// the middle of the list is the median
		assertThat(scores.scoreOf(ids.get(2)).score()).isCloseTo(5.5, within(1e-9));
		// the best entry (percentile 0.9070708539020353) on that curve, from Python's statistics.NormalDist
		assertThat(scores.scoreOf(ids.get(0)).score()).isCloseTo(7.756457429137724, within(1e-9));
		for (int i = 1; i < ids.size(); i++) {
			assertThat(scores.scoreOf(ids.get(i)).score()).isLessThan(scores.scoreOf(ids.get(i - 1)).score());
		}
	}

}
