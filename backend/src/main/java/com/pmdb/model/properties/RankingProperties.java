package com.pmdb.model.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * The entry ranking (step 23.4, plan.md → Feature 14 "Closest readings" and "Score"):
 * <ul>
 * <li>{@code tokenSecret}: the server secret the round tokens are signed with (HMAC-SHA256), from
 * {@code APP_RANKING_TOKEN_SECRET} in {@code backend/.env}. Checked at startup ({@code service/RoundTokens}). Never
 * logged.</li>
 * <li>{@code scoreMedian} and {@code scoreSpread} (2026-11-30): the score curve's median and spread, from
 * {@code APP_RANKING_SCORE_MEDIAN} / {@code APP_RANKING_SCORE_SPREAD}. Missing or empty (an empty line in an env file
 * binds as null) means the defaults {@value #DEFAULT_SCORE_MEDIAN} and {@value #DEFAULT_SCORE_SPREAD}. Checked at
 * startup ({@code service/ScoreCurve}).</li>
 * </ul>
 */
@ConfigurationProperties(prefix = "app.ranking")
public record RankingProperties(String tokenSecret, Double scoreMedian, Double scoreSpread) {

	public static final double DEFAULT_SCORE_MEDIAN = 6.5;

	public static final double DEFAULT_SCORE_SPREAD = 0.8;

	@ConstructorBinding
	public RankingProperties {
		scoreMedian = scoreMedian == null ? DEFAULT_SCORE_MEDIAN : scoreMedian;
		scoreSpread = scoreSpread == null ? DEFAULT_SCORE_SPREAD : scoreSpread;
	}

	/** Only the token secret; the score curve's defaults. */
	public RankingProperties(String tokenSecret) {
		this(tokenSecret, null, null);
	}

	@Override
	public String toString() {
		return "RankingProperties[tokenSecret redacted, scoreMedian=" + scoreMedian + ", scoreSpread=" + scoreSpread
				+ "]";
	}

}
