package com.pmdb.security;

import com.pmdb.model.properties.SsoProperties;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.stereotype.Component;

/**
 * The demo backend refuses to start unless it is configured with the demo's own login ({@link DemoSso#ISSUER}; demo
 * build only, docs/architecture.md → "Demo build"), so the demo image can never run with the real configuration by
 * mistake.
 * <p>
 * Checked in the constructor, so the context fails while it starts, before any {@code ApplicationRunner} (the demo
 * seeder) runs. It is also a Flyway customizer (one that changes nothing): Flyway's auto-configuration asks for every
 * customizer before it builds Flyway, so the guard has refused before a migration could touch a database.
 */
@Component
public class DemoConfigGuard implements FlywayConfigurationCustomizer {

	public DemoConfigGuard(SsoProperties sso) {
		if (!DemoSso.ISSUER.equals(sso.issuer())) {
			throw new IllegalStateException("The demo refuses to start: APP_SSO_ISSUER is not " + DemoSso.ISSUER
					+ ". The demo runs only with the demo configuration (docker/demo.env), never with the real one.");
		}
	}

	@Override
	public void customize(FluentConfiguration configuration) {
		// nothing to change: being a customizer only makes Flyway wait for the check in the constructor
	}

}
