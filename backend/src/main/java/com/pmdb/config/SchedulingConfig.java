package com.pmdb.config;

import com.pmdb.model.properties.EpisodeProperties;
import com.pmdb.service.EpisodeCheckService;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/** When the app does something by itself: the daily episode check (step 35), {@code -} = never. */
@Configuration
@EnableScheduling
public class SchedulingConfig implements SchedulingConfigurer {

	private final EpisodeCheckService episodeCheck;

	private final EpisodeProperties episodes;

	public SchedulingConfig(EpisodeCheckService episodeCheck, EpisodeProperties episodes) {
		this.episodeCheck = episodeCheck;
		this.episodes = episodes;
	}

	@Override
	public void configureTasks(ScheduledTaskRegistrar tasks) {
		// "-" (ScheduledTaskRegistrar.CRON_DISABLED) registers nothing
		tasks.addCronTask(episodeCheck::run, episodes.cron());
	}

}
