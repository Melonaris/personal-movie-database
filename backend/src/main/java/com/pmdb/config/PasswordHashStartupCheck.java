package com.pmdb.config;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Refuses to start when a password hash is missing, is not valid BCrypt, or both hashes are identical. */
@Component
public class PasswordHashStartupCheck {

	private static final Pattern BCRYPT = Pattern.compile("^[$]2[aby][$][0-9]{2}[$][./A-Za-z0-9]{53}$");

	public PasswordHashStartupCheck(AuthProperties props) {
		validate(props.passwordHashNormal(), props.passwordHashFull());
	}

	/** Messages name the setting only, never the value. */
	public static void validate(String normal, String full) {
		check("APP_PASSWORD_HASH_NORMAL", normal);
		check("APP_PASSWORD_HASH_FULL", full);
		if (normal.trim().equals(full.trim())) {
			throw new IllegalStateException(
					"APP_PASSWORD_HASH_NORMAL and APP_PASSWORD_HASH_FULL are identical: use two different passwords.");
		}
	}

	private static void check(String name, String value) {
		if (value == null || value.isBlank()) {
			throw new IllegalStateException(name + " is missing. Create one with: java -jar backend.jar hash-password");
		}
		if (!BCRYPT.matcher(value.trim()).matches()) {
			throw new IllegalStateException(name + " is not a valid BCrypt hash. Create one with: java -jar backend.jar hash-password");
		}
	}

}
