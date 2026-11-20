package com.pmdb.security;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.CharBuffer;
import java.util.Arrays;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * {@code java -jar backend.jar hash-password}: asks for the normal-mode and the full-mode password, each twice to
 * confirm, refuses the same password for both (it would be refused at login, review R38) and prints both BCrypt
 * hashes as the two {@code backend/.env} lines {@code APP_PASSWORD_HASH_NORMAL=...} and
 * {@code APP_PASSWORD_HASH_FULL=...} on stdout. Printing them to the operator's own terminal is the command's purpose;
 * they are never logged. Runs without starting Spring, so it needs no database and no .env.
 * <p>
 * On a console the passwords are read without echo, and a mismatched or empty entry is asked again (three tries per
 * password). When stdin is not a terminal it reads <b>four lines</b> in the order of the prompts: the normal password,
 * the normal password again, the full password, the full password again; any problem ends the command with exit
 * code 1 and a message on stderr, and nothing on stdout.
 */
public final class HashPasswordCommand {

	public static final String NAME = "hash-password";

	private static final int CONSOLE_TRIES = 3;

	private static final String PIPED_HINT = " Expected four lines on stdin: the normal password, the normal password"
			+ " again, the full password, the full password again.";

	private HashPasswordCommand() {
	}

	/** Where the passwords come from: the console without echo, or stdin line by line. Null at end of input. */
	@FunctionalInterface
	public interface PasswordPrompt {

		char[] read(String prompt) throws IOException;

	}

	/** Returns the process exit code. {@code console} may be null (piped input); then stdin is read line by line. */
	public static int run(Console console, InputStream in, PrintStream out, PrintStream err) {
		if (console != null) {
			return run(console::readPassword, true, out, err);
		}
		BufferedReader reader = new BufferedReader(new InputStreamReader(in));
		return run(prompt -> {
			String line = reader.readLine();
			return line == null ? null : line.toCharArray();
		}, false, out, err);
	}

	static int run(PasswordPrompt prompt, boolean interactive, PrintStream out, PrintStream err) {
		char[] normal = null;
		char[] full = null;
		try {
			normal = ask(prompt, interactive, "normal-mode", err);
			if (normal == null) {
				return 1;
			}
			full = ask(prompt, interactive, "full-mode", err);
			if (full == null) {
				return 1;
			}
			if (Arrays.equals(normal, full)) {
				err.println("The normal-mode and the full-mode password are the same. Use two different passwords:"
						+ " a password that matches both hashes is refused at login.");
				return 1;
			}
			BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
			String normalHash = encoder.encode(CharBuffer.wrap(normal));
			String fullHash = encoder.encode(CharBuffer.wrap(full));
			out.println("APP_PASSWORD_HASH_NORMAL=" + normalHash);
			out.println("APP_PASSWORD_HASH_FULL=" + fullHash);
			return 0;
		}
		catch (IOException e) {
			err.println("Could not read the password: " + e.getMessage());
			return 1;
		}
		finally {
			wipe(normal);
			wipe(full);
		}
	}

	/** One password, entered twice. Null (after a message on stderr) if it can't be had. */
	private static char[] ask(PasswordPrompt prompt, boolean interactive, String mode, PrintStream err)
			throws IOException {
		int tries = interactive ? CONSOLE_TRIES : 1;
		for (int i = 1; i <= tries; i++) {
			char[] first = prompt.read(capitalized(mode) + " password: ");
			char[] second = first == null ? null : prompt.read("Repeat the " + mode + " password: ");
			if (second == null) {
				wipe(first);
				err.println("No input for the " + mode + " password." + (interactive ? "" : PIPED_HINT));
				return null;
			}
			String problem = blank(first) ? "The " + mode + " password must not be empty."
					: !Arrays.equals(first, second) ? "The two entries of the " + mode + " password do not match."
							: null;
			wipe(second);
			if (problem == null) {
				return first;
			}
			wipe(first);
			if (!interactive) {
				err.println(problem + PIPED_HINT);
				return null;
			}
			err.println(i < tries ? problem + " Please try again." : problem + " Giving up after " + tries + " tries.");
		}
		return null;
	}

	private static String capitalized(String s) {
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private static boolean blank(char[] chars) {
		for (char c : chars) {
			if (!Character.isWhitespace(c)) {
				return false;
			}
		}
		return true;
	}

	private static void wipe(char[] chars) {
		if (chars != null) {
			Arrays.fill(chars, '\0');
		}
	}

}
