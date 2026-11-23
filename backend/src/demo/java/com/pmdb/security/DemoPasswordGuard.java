package com.pmdb.security;

import com.pmdb.model.properties.AuthProperties;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * The demo backend refuses to start unless both configured hashes are hashes of the demo passwords (demo build only;
 * docs/architecture.md → "Demo build"), so the demo image can never run with the real configuration by mistake. A
 * BCrypt {@code matches}, not a string compare: every hash of a demo password passes, any other hash fails.
 * <p>
 * Checked in the constructor, so the context fails while it starts, before any {@code ApplicationRunner} (the demo
 * seeder) runs. It is also a Flyway customizer (one that changes nothing): Flyway's auto-configuration asks for every
 * customizer before it builds Flyway, so the guard has refused before a migration could touch a database. The error
 * names the setting and the reason, never a hash or a password.
 */
@Component
public class DemoPasswordGuard implements FlywayConfigurationCustomizer {

	/** The normal-mode demo password (the one {@code docker/demo.env}'s APP_PASSWORD_HASH_NORMAL was made from). */
	public static final String NORMAL_PASSWORD = "demo-normal";

	/** The full-mode demo password (the one {@code docker/demo.env}'s APP_PASSWORD_HASH_FULL was made from). */
	public static final String FULL_PASSWORD = "demo-full";

	public DemoPasswordGuard(AuthProperties props, PasswordEncoder encoder) {
		List<String> wrong = new ArrayList<>();
		if (!matches(encoder, NORMAL_PASSWORD, props.passwordHashNormal())) {
			wrong.add("APP_PASSWORD_HASH_NORMAL is not a hash of the demo normal-mode password");
		}
		if (!matches(encoder, FULL_PASSWORD, props.passwordHashFull())) {
			wrong.add("APP_PASSWORD_HASH_FULL is not a hash of the demo full-mode password");
		}
		if (!wrong.isEmpty()) {
			throw new IllegalStateException("The demo refuses to start: " + String.join("; ", wrong)
					+ ". The demo runs only with the demo configuration (docker/demo.env), never with the real one.");
		}
	}

	private static boolean matches(PasswordEncoder encoder, String password, String hash) {
		return hash != null && !hash.isBlank() && encoder.matches(password, hash.trim());
	}

	@Override
	public void customize(FluentConfiguration configuration) {
		// nothing to change: being a customizer only makes Flyway wait for the check in the constructor
	}

}
