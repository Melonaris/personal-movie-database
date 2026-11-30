package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pmdb.model.properties.RankingProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;

/**
 * The score curve (plan.md → Feature 14 "Score"): a percentile through the inverse normal CDF and a logistic onto 1 to
 * 10, the median and spread from {@code app.ranking.score-median} / {@code score-spread} (env
 * {@code APP_RANKING_SCORE_MEDIAN} / {@code APP_RANKING_SCORE_SPREAD}), checked at startup.
 */
class ScoreCurveTest {

	private static final double M = 6.0;

	private static final double S = 1.0;

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(RankingProperties.class)
	static class Ranking {

	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Ranking.class,
			ScoreCurve.class);

	/** The placeholders of application.yml, so an env value is resolved exactly as in the app. */
	private static final String[] PLACEHOLDERS = { "app.ranking.score-median=${APP_RANKING_SCORE_MEDIAN:6.0}",
			"app.ranking.score-spread=${APP_RANKING_SCORE_SPREAD:1.0}" };

	// The values (default median 6.0, spread 1.0; references from Python's statistics.NormalDist)

	@Test
	void theMiddleOfTheListScoresTheMedian() {
		assertThat(ScoreCurve.score(0.5, M, S)).isCloseTo(6.0, within(1e-12));
		assertThat(ScoreCurve.score(0.5, 5.5, 1.2)).isCloseTo(5.5, within(1e-12));
		assertThat(ScoreCurve.score(0.5, 7.0, 0.5)).isCloseTo(7.0, within(1e-12));
	}

	@Test
	void theDefaultCurveMatchesTheReferenceValues() {
		assertThat(ScoreCurve.score(0.10, M, S)).isCloseTo(3.31852422492854, within(1e-9));
		assertThat(ScoreCurve.score(0.25, M, S)).isCloseTo(4.501366686263246, within(1e-9));
		assertThat(ScoreCurve.score(0.75, M, S)).isCloseTo(7.394166123833731, within(1e-9));
		assertThat(ScoreCurve.score(0.90, M, S)).isCloseTo(8.364463231284617, within(1e-9));
		assertThat(ScoreCurve.score(0.99, M, S)).isCloseTo(9.347854066398359, within(1e-9));
		// the worst and the best of 100
		assertThat(ScoreCurve.score(0.005, M, S)).isCloseTo(1.7816727805800188, within(1e-9));
		assertThat(ScoreCurve.score(0.995, M, S)).isCloseTo(9.483582644830586, within(1e-9));
		// the rough values given with the new defaults, rounded
		assertThat(ScoreCurve.score(0.10, M, S)).isCloseTo(3.3, within(0.05));
		assertThat(ScoreCurve.score(0.25, M, S)).isCloseTo(4.5, within(0.05));
		assertThat(ScoreCurve.score(0.75, M, S)).isCloseTo(7.4, within(0.05));
		assertThat(ScoreCurve.score(0.90, M, S)).isCloseTo(8.4, within(0.05));
		assertThat(ScoreCurve.score(0.99, M, S)).isCloseTo(9.35, within(0.005));
		assertThat(ScoreCurve.score(0.005, M, S)).isCloseTo(1.78, within(0.005));
		assertThat(ScoreCurve.score(0.995, M, S)).isCloseTo(9.48, within(0.005));
	}

	@Test
	void otherMediansAndSpreadsMatchTheirReferenceValues() {
		assertThat(ScoreCurve.score(0.1, 5.5, 1.2)).isCloseTo(3.3021216840253254, within(1e-9));
		assertThat(ScoreCurve.score(0.9, 5.5, 1.2)).isCloseTo(7.697878315974675, within(1e-9));
		assertThat(ScoreCurve.score(0.1, 7.0, 0.5)).isCloseTo(2.201921375556018, within(1e-9));
		assertThat(ScoreCurve.score(0.9, 7.0, 0.5)).isCloseTo(9.666073544000174, within(1e-9));
	}

	@Test
	void oneAndTenAreNeverReached() {
		// the percentile is clamped into [1e-12, 1 − 1e-12]: the ends stay inside (1, 10), no clamping of the score
		for (double p : new double[] { 0, 1e-300, 1e-12, 1 - 1e-12, 1 }) {
			double score = ScoreCurve.score(p, M, S);
			assertThat(score).as("p = " + p).isGreaterThan(1.0).isLessThan(10.0);
		}
		assertThat(ScoreCurve.score(0, M, S)).isCloseTo(1.0099000417296287, within(1e-6));
		assertThat(ScoreCurve.score(1, M, S)).isCloseTo(9.993661482760873, within(1e-6));
		assertThat(ScoreCurve.score(0, M, S)).isEqualTo(ScoreCurve.score(1e-13, M, S));
		assertThat(ScoreCurve.score(1, M, S)).isEqualTo(ScoreCurve.score(1 - 1e-13, M, S));
	}

	@Test
	void theCurveRisesWithThePercentile() {
		double previous = 1.0;
		for (int i = 1; i < 1000; i++) {
			double score = ScoreCurve.score(i / 1000.0, M, S);
			assertThat(score).isGreaterThan(previous);
			previous = score;
		}
	}

	// The settings and the startup check

	@Test
	void withoutSettingsTheDefaultsApply() {
		runner.run(context -> {
			assertThat(context).hasNotFailed();
			ScoreCurve curve = context.getBean(ScoreCurve.class);
			assertThat(curve.median()).isEqualTo(6.0);
			assertThat(curve.spread()).isEqualTo(1.0);
			assertThat(curve.score(0.9)).isCloseTo(8.364463231284617, within(1e-9));
		});
	}

	@Test
	void unsetEnvValuesMeanTheDefaults() {
		runner.withPropertyValues(PLACEHOLDERS).run(context -> {
			assertThat(context).hasNotFailed();
			ScoreCurve curve = context.getBean(ScoreCurve.class);
			assertThat(curve.median()).isEqualTo(6.0);
			assertThat(curve.spread()).isEqualTo(1.0);
		});
	}

	@Test
	void emptyEnvValuesMeanTheDefaults() {
		// an empty line in an env file ("APP_RANKING_SCORE_MEDIAN=") sets the variable to "", which the placeholder's
		// default doesn't replace
		runner.withPropertyValues(PLACEHOLDERS)
			.withPropertyValues("APP_RANKING_SCORE_MEDIAN=", "APP_RANKING_SCORE_SPREAD=")
			.run(context -> {
				assertThat(context).hasNotFailed();
				ScoreCurve curve = context.getBean(ScoreCurve.class);
				assertThat(curve.median()).isEqualTo(6.0);
				assertThat(curve.spread()).isEqualTo(1.0);
			});
	}

	@Test
	void configuredValuesChangeTheCurve() {
		runner.withPropertyValues(PLACEHOLDERS)
			.withPropertyValues("APP_RANKING_SCORE_MEDIAN=5.5", "APP_RANKING_SCORE_SPREAD=1.2")
			.run(context -> {
				assertThat(context).hasNotFailed();
				ScoreCurve curve = context.getBean(ScoreCurve.class);
				assertThat(curve.median()).isEqualTo(5.5);
				assertThat(curve.spread()).isEqualTo(1.2);
				assertThat(curve.score(0.5)).isCloseTo(5.5, within(1e-12));
				assertThat(curve.score(0.1)).isCloseTo(3.3021216840253254, within(1e-9));
			});
	}

	@Test
	void invalidValuesStopTheStart() {
		String[][] invalid = { { "APP_RANKING_SCORE_MEDIAN=1", "APP_RANKING_SCORE_MEDIAN" },
				{ "APP_RANKING_SCORE_MEDIAN=10", "APP_RANKING_SCORE_MEDIAN" },
				{ "APP_RANKING_SCORE_MEDIAN=0.5", "APP_RANKING_SCORE_MEDIAN" },
				{ "APP_RANKING_SCORE_MEDIAN=12", "APP_RANKING_SCORE_MEDIAN" },
				{ "APP_RANKING_SCORE_MEDIAN=NaN", "APP_RANKING_SCORE_MEDIAN" },
				{ "APP_RANKING_SCORE_SPREAD=0", "APP_RANKING_SCORE_SPREAD" },
				{ "APP_RANKING_SCORE_SPREAD=-0.5", "APP_RANKING_SCORE_SPREAD" },
				{ "APP_RANKING_SCORE_SPREAD=Infinity", "APP_RANKING_SCORE_SPREAD" } };
		for (String[] setting : invalid) {
			runner.withPropertyValues(PLACEHOLDERS).withPropertyValues(setting[0]).run(context -> {
				assertThat(context).as(setting[0]).hasFailed();
				Throwable cause = NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure());
				assertThat(cause).as(setting[0]).isInstanceOf(IllegalStateException.class);
				assertThat(cause.getMessage()).as(setting[0]).contains(setting[1]);
			});
		}
	}

	@Test
	void notANumberStopsTheStart() {
		runner.withPropertyValues(PLACEHOLDERS).withPropertyValues("APP_RANKING_SCORE_SPREAD=wide").run(context -> {
			assertThat(context).hasFailed();
		});
	}

}
