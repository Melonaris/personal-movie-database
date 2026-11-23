package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestSupplement;
import com.pmdb.model.properties.AuthProperties;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationInitializer;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * The demo backend starts only with hashes of the two demo passwords (docs/architecture.md → "Demo build"). The
 * context holds what the real one has for this: the binding of {@code app.auth}, the BCrypt encoder, the existing
 * startup check and the guard.
 */
class DemoPasswordGuardTest {

	private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder();

	private static final String DEMO_NORMAL = BCRYPT.encode(DemoPasswordGuard.NORMAL_PASSWORD);

	private static final String DEMO_FULL = BCRYPT.encode(DemoPasswordGuard.FULL_PASSWORD);

	/** Hashes of other passwords: valid BCrypt, so only the guard can refuse them. */
	private static final String OTHER_NORMAL = BCRYPT.encode("normal-test-password");

	private static final String OTHER_FULL = BCRYPT.encode("full-test-password");

	private static final String NORMAL_REASON = "APP_PASSWORD_HASH_NORMAL is not a hash of the demo normal-mode password";

	private static final String FULL_REASON = "APP_PASSWORD_HASH_FULL is not a hash of the demo full-mode password";

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(AuthProperties.class)
	static class Auth {

		@Bean
		PasswordEncoder passwordEncoder() {
			return new BCryptPasswordEncoder();
		}

	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Auth.class,
			DemoPasswordGuard.class, PasswordHashStartupCheck.class);

	private static String[] hashes(String normal, String full) {
		return new String[] { "app.auth.password-hash-normal=" + normal, "app.auth.password-hash-full=" + full };
	}

	/** The guard's error: the reasons named, no hash and no password in it. */
	private static String refusal(AssertableApplicationContext context) {
		assertThat(context).hasFailed();
		Throwable cause = NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure());
		assertThat(cause).isInstanceOf(IllegalStateException.class);
		String message = cause.getMessage();
		assertThat(message).startsWith("The demo refuses to start: ");
		for (String secret : List.of(DEMO_NORMAL, DEMO_FULL, OTHER_NORMAL, OTHER_FULL, DemoPasswordGuard.NORMAL_PASSWORD,
				DemoPasswordGuard.FULL_PASSWORD, "$2a$")) {
			assertThat(message).doesNotContain(secret);
		}
		return message;
	}

	@Test
	void startsWithTheDemoHashes() {
		runner.withPropertyValues(hashes(DEMO_NORMAL, DEMO_FULL))
			.run(context -> assertThat(context).hasNotFailed().hasSingleBean(DemoPasswordGuard.class));
	}

	@Test
	void refusesAnotherNormalHash() {
		runner.withPropertyValues(hashes(OTHER_NORMAL, DEMO_FULL)).run(context -> {
			String message = refusal(context);
			assertThat(message).contains(NORMAL_REASON).doesNotContain(FULL_REASON);
		});
	}

	@Test
	void refusesAnotherFullHash() {
		runner.withPropertyValues(hashes(DEMO_NORMAL, OTHER_FULL)).run(context -> {
			String message = refusal(context);
			assertThat(message).contains(FULL_REASON).doesNotContain(NORMAL_REASON);
		});
	}

	@Test
	void refusesBothOtherHashes() {
		runner.withPropertyValues(hashes(OTHER_NORMAL, OTHER_FULL))
			.run(context -> assertThat(refusal(context)).contains(NORMAL_REASON).contains(FULL_REASON));
	}

	/** The demo hashes in each other's places: each hash is of a demo password, but of the wrong mode's. */
	@Test
	void refusesTheDemoHashesSwapped() {
		runner.withPropertyValues(hashes(DEMO_FULL, DEMO_NORMAL))
			.run(context -> assertThat(refusal(context)).contains(NORMAL_REASON).contains(FULL_REASON));
	}

	/** An empty hash: the guard or the existing startup check refuses it, whichever runs first; it never starts. */
	@Test
	void refusesAnEmptyHash() {
		runner.withPropertyValues(hashes("", DEMO_FULL)).run(context -> {
			assertThat(context).hasFailed();
			assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("APP_PASSWORD_HASH_NORMAL");
		});
		runner.withPropertyValues(hashes(DEMO_NORMAL, "")).run(context -> {
			assertThat(context).hasFailed();
			assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("APP_PASSWORD_HASH_FULL");
		});
	}

	@Test
	void refusesMissingHashes() {
		new ApplicationContextRunner().withUserConfiguration(Auth.class, DemoPasswordGuard.class)
			.run(context -> assertThat(refusal(context)).contains(NORMAL_REASON).contains(FULL_REASON));
	}

	/**
	 * A bean that needs the migration, created before the guard (registered first; constructor injection, so the
	 * migration runs while this bean is created), like a repository the context happens to build early.
	 */
	static class NeedsTheMigrationFirst {

		NeedsTheMigrationFirst(FlywayMigrationInitializer migration) {
		}

	}

	/**
	 * Flyway can't migrate before the guard has checked: even when something needs the migration before the guard's
	 * turn, building Flyway asks for its customizers, the guard among them. The database here is unreachable: with the
	 * demo hashes the context fails on it (so the migration was really about to run), with other hashes on the guard.
	 * (Checked once by hand: without the customizer the first case fails on the database instead.)
	 */
	@Test
	void refusesBeforeFlywayMigrates() {
		ApplicationContextRunner withFlyway = new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class, FlywayAutoConfiguration.class))
			.withUserConfiguration(NeedsTheMigrationFirst.class, Auth.class, DemoPasswordGuard.class)
			.withPropertyValues("spring.datasource.url=jdbc:postgresql://127.0.0.1:1/unreachable",
					"spring.datasource.username=nobody", "spring.datasource.password=nothing",
					"spring.datasource.hikari.connection-timeout=250");
		withFlyway.withPropertyValues(hashes(OTHER_NORMAL, OTHER_FULL))
			.run(context -> assertThat(refusal(context)).contains(NORMAL_REASON).contains(FULL_REASON));
		withFlyway.withPropertyValues(hashes(DEMO_NORMAL, DEMO_FULL)).run(context -> {
			assertThat(context).hasFailed();
			assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()).getMessage())
				.doesNotContain("The demo refuses to start");
		});
	}

	/** The demo run's shared tests log in with the demo passwords (test supplement), the ones the guard accepts. */
	@Test
	void theDemoRunLogsInWithTheDemoPasswords() {
		assertThat(TestSupplement.merged(Map.of(), TestSupplement.PASSWORDS))
			.containsExactlyInAnyOrderEntriesOf(Map.of("normal", DemoPasswordGuard.NORMAL_PASSWORD, "full",
					DemoPasswordGuard.FULL_PASSWORD));
		assertThat(AuthTestSupport.NORMAL_PASSWORD).isEqualTo(DemoPasswordGuard.NORMAL_PASSWORD);
		assertThat(AuthTestSupport.FULL_PASSWORD).isEqualTo(DemoPasswordGuard.FULL_PASSWORD);
	}

}
