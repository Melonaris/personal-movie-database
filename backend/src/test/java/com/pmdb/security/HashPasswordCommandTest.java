package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class HashPasswordCommandTest {

	@Test
	void printsMatchingBcryptHashFromStdin() {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int code = HashPasswordCommand.run(null, new ByteArrayInputStream("hunter2\n".getBytes()), new PrintStream(out),
				new PrintStream(new ByteArrayOutputStream()));
		assertThat(code).isZero();
		assertThat(new BCryptPasswordEncoder().matches("hunter2", out.toString().trim())).isTrue();
	}

	@Test
	void failsOnEmptyPassword() {
		int code = HashPasswordCommand.run(null, new ByteArrayInputStream("\n".getBytes()),
				new PrintStream(new ByteArrayOutputStream()), new PrintStream(new ByteArrayOutputStream()));
		assertThat(code).isEqualTo(1);
	}

}
