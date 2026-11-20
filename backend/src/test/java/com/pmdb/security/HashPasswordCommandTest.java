package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * {@code hash-password} asks for the normal and the full password, each twice, refuses the same password for both and
 * prints both {@code .env} lines (review R38). Piped input: four lines in the order of the prompts.
 */
class HashPasswordCommandTest {

	private final ByteArrayOutputStream out = new ByteArrayOutputStream();

	private final ByteArrayOutputStream err = new ByteArrayOutputStream();

	private int piped(String stdin) {
		return HashPasswordCommand.run(null, new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8)),
				new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
	}

	private String out() {
		return out.toString(StandardCharsets.UTF_8);
	}

	private String err() {
		return err.toString(StandardCharsets.UTF_8);
	}

	@Test
	void printsBothEnvLinesFromFourPipedLines() {
		assertThat(piped("normal-pw\nnormal-pw\nfull-pw\nfull-pw\n")).isZero();
		String[] lines = out().strip().split("\\R");
		assertThat(lines).hasSize(2);
		assertThat(lines[0]).startsWith("APP_PASSWORD_HASH_NORMAL=$2a$10$");
		assertThat(lines[1]).startsWith("APP_PASSWORD_HASH_FULL=$2a$10$");
		BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
		String normal = lines[0].substring("APP_PASSWORD_HASH_NORMAL=".length());
		String full = lines[1].substring("APP_PASSWORD_HASH_FULL=".length());
		assertThat(bcrypt.matches("normal-pw", normal)).isTrue();
		assertThat(bcrypt.matches("full-pw", full)).isTrue();
		assertThat(bcrypt.matches("full-pw", normal)).isFalse();
		assertThatCode(() -> PasswordHashStartupCheck.validate(normal, full)).doesNotThrowAnyException();
		assertThat(err()).isEmpty();
	}

	@Test
	void refusesTheSamePasswordForBoth() {
		assertThat(piped("same\nsame\nsame\nsame\n")).isEqualTo(1);
		assertThat(out()).isEmpty();
		assertThat(err()).contains("same").contains("different").doesNotContain("$2a$");
	}

	@Test
	void refusesWhenTheTwoEntriesOfAPasswordDiffer() {
		assertThat(piped("normal-pw\nnormal-typo\nfull-pw\nfull-pw\n")).isEqualTo(1);
		assertThat(out()).isEmpty();
		assertThat(err()).contains("normal").contains("do not match").doesNotContain("normal-pw");

		out.reset();
		err.reset();
		assertThat(piped("normal-pw\nnormal-pw\nfull-pw\nfull-typo\n")).isEqualTo(1);
		assertThat(out()).isEmpty();
		assertThat(err()).contains("full").contains("do not match");
	}

	@Test
	void refusesAnEmptyPassword() {
		assertThat(piped("\n\nfull-pw\nfull-pw\n")).isEqualTo(1);
		assertThat(out()).isEmpty();
		assertThat(err()).contains("must not be empty");
	}

	@Test
	void refusesMissingLines() {
		assertThat(piped("normal-pw\nnormal-pw\nfull-pw\n")).isEqualTo(1);
		assertThat(out()).isEmpty();
		assertThat(err()).contains("four lines");
	}

	/** A scripted console: answers the prompts in order and records them. */
	private static final class ScriptedPrompt implements HashPasswordCommand.PasswordPrompt {

		final Deque<String> answers;

		final List<String> prompts = new ArrayList<>();

		ScriptedPrompt(String... answers) {
			this.answers = new ArrayDeque<>(List.of(answers));
		}

		@Override
		public char[] read(String prompt) {
			prompts.add(prompt);
			String answer = answers.poll();
			return answer == null ? null : answer.toCharArray();
		}

	}

	private int interactive(ScriptedPrompt prompt) {
		return HashPasswordCommand.run(prompt, true, new PrintStream(out, true, StandardCharsets.UTF_8),
				new PrintStream(err, true, StandardCharsets.UTF_8));
	}

	@Test
	void onAConsoleAMismatchAsksAgain() {
		ScriptedPrompt prompt = new ScriptedPrompt("n1", "typo", "n1", "n1", "f1", "f1");
		assertThat(interactive(prompt)).isZero();
		assertThat(prompt.prompts).containsExactly("Normal-mode password: ", "Repeat the normal-mode password: ",
				"Normal-mode password: ", "Repeat the normal-mode password: ", "Full-mode password: ",
				"Repeat the full-mode password: ");
		assertThat(err()).contains("do not match").contains("try again");
		assertThat(out().strip().split("\\R")).hasSize(2);
	}

	@Test
	void onAConsoleItGivesUpAfterThreeMismatches() {
		ScriptedPrompt prompt = new ScriptedPrompt("a", "b", "a", "b", "a", "b", "f", "f");
		assertThat(interactive(prompt)).isEqualTo(1);
		assertThat(prompt.prompts).hasSize(6);
		assertThat(out()).isEmpty();
	}

	@Test
	void onAConsoleTheSamePasswordForBothIsRefused() {
		assertThat(interactive(new ScriptedPrompt("same", "same", "same", "same"))).isEqualTo(1);
		assertThat(out()).isEmpty();
		assertThat(err()).contains("different");
	}

	@Test
	void onAConsoleEndOfInputStops() {
		assertThat(interactive(new ScriptedPrompt("n1"))).isEqualTo(1);
		assertThat(out()).isEmpty();
	}

}
