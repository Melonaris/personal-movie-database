package com.pmdb.security;

import com.pmdb.model.properties.AuthProperties;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Refuses to start when a password hash is missing, is not valid BCrypt, or both hashes are identical strings. Two
 * hashes of the same password are different strings (BCrypt salts each one), so this can't catch them; the login
 * refuses such a password instead ({@code AuthService.login}, review R38).
 */
@Component
public class PasswordHashStartupCheck {

	private static final Pattern BCRYPT = Pattern.compile("^[$]2[aby][$][0-9]{2}[$][./A-Za-z0-9]{53}$");
	private static final Logger log = LoggerFactory.getLogger(PasswordHashStartupCheck.class);

	public PasswordHashStartupCheck(AuthProperties props) {
		validate(props.passwordHashNormal(), props.passwordHashFull());
		if (!cost(props.passwordHashNormal()).equals(cost(props.passwordHashFull()))) {
			// login checks both hashes every time; different costs would make the two logins take different times
			log.warn("APP_PASSWORD_HASH_NORMAL and APP_PASSWORD_HASH_FULL use different BCrypt costs:"
					+ " create both with the same hash-password command so both logins take the same time.");
		}
	}

	/** The cost part of a valid BCrypt hash, e.g. "10". */
	static String cost(String hash) {
		return hash.trim().substring(4, 6);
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
