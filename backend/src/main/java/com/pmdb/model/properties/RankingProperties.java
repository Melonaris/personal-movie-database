package com.pmdb.model.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The entry ranking (step 23.4, plan.md → Feature 14 "Closest readings"): {@code tokenSecret} is the server secret the
 * round tokens are signed with (HMAC-SHA256), from {@code APP_RANKING_TOKEN_SECRET} in {@code backend/.env}. Checked
 * at startup ({@code service/RoundTokens}). Never logged.
 */
@ConfigurationProperties(prefix = "app.ranking")
public record RankingProperties(String tokenSecret) {

	@Override
	public String toString() {
		return "RankingProperties[tokenSecret redacted]";
	}

}
