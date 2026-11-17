package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class PasswordHashStartupCheckTest {

	private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);

	@Test
	void acceptsTwoDifferentValidHashes() {
		assertThatCode(() -> PasswordHashStartupCheck.validate(encoder.encode("a"), encoder.encode("b"))).doesNotThrowAnyException();
	}

	@Test
	void rejectsMissingHash() {
		assertThatThrownBy(() -> PasswordHashStartupCheck.validate("", encoder.encode("b")))
				.hasMessageContaining("APP_PASSWORD_HASH_NORMAL is missing");
		assertThatThrownBy(() -> PasswordHashStartupCheck.validate(encoder.encode("a"), null))
				.hasMessageContaining("APP_PASSWORD_HASH_FULL is missing");
	}

	@Test
	void rejectsInvalidHashWithoutLeakingIt() {
		assertThatThrownBy(() -> PasswordHashStartupCheck.validate("secret-plaintext", encoder.encode("b")))
				.hasMessageContaining("not a valid BCrypt hash")
				.satisfies(e -> assertThat(e.getMessage()).doesNotContain("secret-plaintext"));
	}

	@Test
	void rejectsIdenticalHashes() {
		String hash = encoder.encode("a");
		assertThatThrownBy(() -> PasswordHashStartupCheck.validate(hash, hash)).hasMessageContaining("identical");
	}

}
