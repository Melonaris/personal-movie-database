package com.pmdb.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** General application beans: the clock, in the server's zone ({@code TZ} in a container), so its "today" is the server's. */
@Configuration
public class AppConfig {

	@Bean
	Clock clock() {
		return Clock.systemDefaultZone();
	}

}
