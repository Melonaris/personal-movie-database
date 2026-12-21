package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

/** The two build ids are the same in the frontend; otherwise every page would load itself again and again. */
@EnabledIf("frontendSourcesPresent")
class BuildIdTest {

	private static final Path UTILS = Path.of("..", "frontend", "src", "app", "utils");

	static boolean frontendSourcesPresent() {
		return Files.isDirectory(UTILS);
	}

	@Test
	void theFrontendHasTheSameBuildIds() throws Exception {
		assertThat(Files.readString(UTILS.resolve("build-id.ts"))).contains("'" + SsoTokenFilter.NORMAL_BUILD_ID + "'")
			.doesNotContain(SsoTokenFilter.FULL_BUILD_ID);
		assertThat(Files.readString(UTILS.resolve("build-id.full.ts"))).contains("'" + SsoTokenFilter.FULL_BUILD_ID + "'");
	}

}
