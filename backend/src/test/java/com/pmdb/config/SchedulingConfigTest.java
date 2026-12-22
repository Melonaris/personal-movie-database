package com.pmdb.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.pmdb.model.properties.EpisodeProperties;
import com.pmdb.service.EpisodeCheckService;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/** Step 35: when the daily episode check is scheduled. */
class SchedulingConfigTest {

	final EpisodeCheckService check = mock(EpisodeCheckService.class);

	private ScheduledTaskRegistrar tasks(String cron) {
		ScheduledTaskRegistrar tasks = new ScheduledTaskRegistrar();
		new SchedulingConfig(check, new EpisodeProperties(cron)).configureTasks(tasks);
		return tasks;
	}

	@Test
	void itRunsAtTenByDefaultAndWhenTheSettingSays() {
		assertThat(tasks("").getCronTaskList()).singleElement().satisfies(task -> {
			assertThat(task.getExpression()).isEqualTo("0 0 10 * * *");
			task.getRunnable().run();
			verify(check).run();
		});
		assertThat(tasks("0 30 6 * * *").getCronTaskList()).singleElement()
			.satisfies(task -> assertThat(task.getExpression()).isEqualTo("0 30 6 * * *"));
	}

	@Test
	void aDashTurnsItOffAndNonsenseStopsTheStart() {
		assertThat(tasks("-").hasTasks()).isFalse();
		assertThatThrownBy(() -> tasks("at ten")).isInstanceOf(IllegalArgumentException.class);
	}

}
