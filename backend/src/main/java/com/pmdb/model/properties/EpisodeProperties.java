package com.pmdb.model.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The daily episode check (step 35, plan.md → Feature 26). {@code cron} is when it runs, a Spring cron expression with
 * six fields in the server's zone, from {@code APP_EPISODES_CRON}; missing or empty means {@value #DEFAULT_CRON} (10:00
 * every day), {@code -} turns it off. An invalid one stops the start.
 */
@ConfigurationProperties(prefix = "app.episodes")
public record EpisodeProperties(String cron) {

	public static final String DEFAULT_CRON = "0 0 10 * * *";

	public EpisodeProperties {
		cron = cron == null || cron.isBlank() ? DEFAULT_CRON : cron.strip();
	}

}
