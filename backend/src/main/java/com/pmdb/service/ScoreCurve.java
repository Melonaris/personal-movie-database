package com.pmdb.service;

import com.pmdb.model.properties.RankingProperties;
import org.springframework.stereotype.Component;

/**
 * The score curve (2026-11-30, plan.md → Feature 14 "Score"; ranking-spec.md section 8, "this app"): what users see of
 * an entry's place in the list. The spec's section 8 value, used as a percentile {@code p}, is clamped into
 * [{@value #MIN_PERCENTILE}, 1 − {@value #MIN_PERCENTILE}] and mapped by {@code z = Φ⁻¹(p)} and
 * {@code score = 1 + 9 / (1 + exp(−(z − c) / s))} with {@code c = −s · ln((M − 1) / (10 − M))}: the middle of the list
 * ({@code p = 0.5}) scores exactly the median {@code M}, a larger spread {@code s} flattens the curve, and 1 and 10 are
 * never reached. The curve only rises, so the order stays the rating order.
 * <p>
 * The median and spread come from {@link RankingProperties} ({@code APP_RANKING_SCORE_MEDIAN},
 * {@code APP_RANKING_SCORE_SPREAD}; defaults 6.0 and 1.0). The constructor is the startup check, like
 * {@link RoundTokens}'s: a median outside (1, 10) or a spread not above 0 stops the app with a message naming the
 * setting.
 */
@Component
public class ScoreCurve {

	/** The percentile is kept this far from 0 and 1, where {@code Φ⁻¹} is infinite. */
	static final double MIN_PERCENTILE = 1e-12;

	private final double median;

	private final double spread;

	public ScoreCurve(RankingProperties props) {
		validate(props.scoreMedian(), props.scoreSpread());
		this.median = props.scoreMedian();
		this.spread = props.scoreSpread();
	}

	/** The startup check of the two settings. */
	public static void validate(double median, double spread) {
		if (!(median > 1 && median < 10)) {
			throw new IllegalStateException(
					"APP_RANKING_SCORE_MEDIAN must lie strictly between 1 and 10 (empty for the default 6.0)");
		}
		if (!(spread > 0 && Double.isFinite(spread))) {
			throw new IllegalStateException(
					"APP_RANKING_SCORE_SPREAD must be a number above 0 (empty for the default 1.0)");
		}
	}

	public double median() {
		return median;
	}

	public double spread() {
		return spread;
	}

	/** The shown score of a percentile on the configured curve. */
	public double score(double percentile) {
		return score(percentile, median, spread);
	}

	/**
	 * The shown score of a percentile (0 to 1; clamped into [1e-12, 1 − 1e-12]) on the curve with this median and
	 * spread: between 1 and 10, never either.
	 */
	public static double score(double percentile, double median, double spread) {
		double p = Math.min(1 - MIN_PERCENTILE, Math.max(MIN_PERCENTILE, percentile));
		double z = NormalQuantile.inverseCdf(p);
		double c = -spread * Math.log((median - 1) / (10 - median));
		return 1 + 9 / (1 + Math.exp(-(z - c) / spread));
	}

}
