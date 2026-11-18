package com.pmdb.security;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.util.Arrays;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * {@code java -jar backend.jar hash-password}: asks for a password and prints its BCrypt hash.
 * Runs without starting Spring, so it needs no database and no .env.
 */
public final class HashPasswordCommand {

	public static final String NAME = "hash-password";

	private HashPasswordCommand() {
	}

	/** Returns the process exit code. {@code console} may be null (piped input); then stdin is read line by line. */
	public static int run(Console console, InputStream in, PrintStream out, PrintStream err) {
		try {
			String password;
			if (console != null) {
				char[] first = console.readPassword("Password: ");
				char[] second = console.readPassword("Repeat password: ");
				if (first == null || second == null || !Arrays.equals(first, second)) {
					err.println("Passwords do not match.");
					return 1;
				}
				password = new String(first);
			}
			else {
				BufferedReader reader = new BufferedReader(new InputStreamReader(in));
				password = reader.readLine();
			}
			if (password == null || password.isBlank()) {
				err.println("The password must not be empty.");
				return 1;
			}
			out.println(new BCryptPasswordEncoder().encode(password));
			return 0;
		}
		catch (IOException e) {
			err.println("Could not read the password: " + e.getMessage());
			return 1;
		}
	}

}
