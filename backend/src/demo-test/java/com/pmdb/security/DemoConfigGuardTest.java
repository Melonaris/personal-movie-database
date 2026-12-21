package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.model.properties.SsoProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationInitializer;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;

/** The demo backend starts only with the demo's own login (docs/architecture.md → "Demo build"). */
class DemoConfigGuardTest {

	private static final String REFUSAL = "The demo refuses to start: APP_SSO_ISSUER";

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(SsoProperties.class)
	static class Sso {

	}

	/** A bean that needs the migration, created before the guard, like a repository the context happens to build early. */
	static class NeedsTheMigrationFirst {

		NeedsTheMigrationFirst(FlywayMigrationInitializer migration) {
		}

	}

	private static ApplicationContextRunner with(ApplicationContextRunner runner, String issuer) {
		return runner.withPropertyValues("app.sso.issuer=" + issuer, "app.sso.jwks-uri=http://127.0.0.1:1/jwks",
				"app.sso.audience=localhost");
	}

	private static String cause(Throwable failure) {
		return NestedExceptionUtils.getMostSpecificCause(failure).getMessage();
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Sso.class,
			DemoConfigGuard.class);

	@Test
	void startsWithTheDemosLoginOnly() {
		with(runner, DemoSso.ISSUER)
			.run(context -> assertThat(context).hasNotFailed().hasSingleBean(DemoConfigGuard.class));
		with(runner, "https://sso.example.org").run(context -> {
			assertThat(context).hasFailed();
			assertThat(cause(context.getStartupFailure())).startsWith(REFUSAL);
		});
	}

	/**
	 * Flyway can't migrate before the guard has checked. The database here is unreachable: with the demo's login the
	 * context fails on it (so the migration was really about to run), with another one on the guard.
	 */
	@Test
	void refusesBeforeFlywayMigrates() {
		ApplicationContextRunner withFlyway = new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class, FlywayAutoConfiguration.class))
			.withUserConfiguration(NeedsTheMigrationFirst.class, Sso.class, DemoConfigGuard.class)
			.withPropertyValues("spring.datasource.url=jdbc:postgresql://127.0.0.1:1/unreachable",
					"spring.datasource.username=nobody", "spring.datasource.password=nothing",
					"spring.datasource.hikari.connection-timeout=250");
		with(withFlyway, "https://sso.example.org").run(context -> {
			assertThat(context).hasFailed();
			assertThat(cause(context.getStartupFailure())).startsWith(REFUSAL);
		});
		with(withFlyway, DemoSso.ISSUER).run(context -> {
			assertThat(context).hasFailed();
			assertThat(cause(context.getStartupFailure())).doesNotContain("The demo refuses to start");
		});
	}

}
