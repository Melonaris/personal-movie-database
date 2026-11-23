package com.pmdb.controller;

import static com.pmdb.security.AuthTestSupport.loginJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.util.StringUtils.countOccurrencesOf;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.repository.AuthSessionRepository;
import com.pmdb.service.LoginRateLimiter;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Review R38: both hashes are of the same password (two BCrypt hashes of one password are different strings, so the
 * startup check lets them through). That password is refused exactly like a wrong one, and only the server log says
 * why. Its own context, because the hashes differ from {@code application.properties}. Not in a profile run whose
 * startup guard accepts only hashes of two given different passwords ({@code pmdb.demo}; docs/architecture.md →
 * "Demo build"): the configuration this test needs can never start there.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@DisabledIfSystemProperty(named = "pmdb.demo", matches = "true")
class AmbiguousPasswordLoginTest {

	private static final String SAME_PASSWORD = "same-test-password-for-both";

	private static final String HASH_NORMAL = new BCryptPasswordEncoder().encode(SAME_PASSWORD);

	private static final String HASH_FULL = new BCryptPasswordEncoder().encode(SAME_PASSWORD);

	private static final String LOG_LINE = "Login refused: the password matches both configured hashes"
			+ " (APP_PASSWORD_HASH_NORMAL and APP_PASSWORD_HASH_FULL)."
			+ " Create new hashes with hash-password using two different passwords.";

	@DynamicPropertySource
	static void sameHashes(DynamicPropertyRegistry registry) {
		registry.add("app.auth.password-hash-normal", () -> HASH_NORMAL);
		registry.add("app.auth.password-hash-full", () -> HASH_FULL);
	}

	@Autowired
	MockMvc mvc;

	@Autowired
	LoginRateLimiter rateLimiter;

	@Autowired
	AuthSessionRepository sessions;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	@AfterEach
	void clean() {
		rateLimiter.reset();
		jdbc.update("delete from auth_session");
	}

	private MockHttpServletResponse postLogin(String password) throws Exception {
		return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginJson(password)))
			.andReturn()
			.getResponse();
	}

	private static Map<String, Object> headers(MockHttpServletResponse r) {
		Map<String, Object> all = new LinkedHashMap<>();
		for (String name : r.getHeaderNames()) {
			all.put(name, r.getHeaders(name));
		}
		return all;
	}

	@Test
	void theStartupCheckLetsTheTwoHashesThrough() {
		assertThat(HASH_NORMAL).isNotEqualTo(HASH_FULL);
	}

	@Test
	void theAnswerIsByteIdenticalToAWrongPassword(CapturedOutput output) throws Exception {
		MockHttpServletResponse wrong = postLogin("wrong");
		MockHttpServletResponse ambiguous = postLogin(SAME_PASSWORD);

		assertThat(ambiguous.getStatus()).isEqualTo(401).isEqualTo(wrong.getStatus());
		assertThat(headers(ambiguous)).isEqualTo(headers(wrong));
		assertThat(ambiguous.getContentAsByteArray()).isEqualTo(wrong.getContentAsByteArray());
		assertThat(ambiguous.getCookies()).isEmpty();
		assertThat(sessions.count()).isZero();

		assertThat(countOccurrencesOf(output.getAll(), LOG_LINE)).as("the log line appears exactly once").isEqualTo(1);
		assertThat(output.getAll()).doesNotContain(SAME_PASSWORD)
			.doesNotContain(HASH_NORMAL)
			.doesNotContain(HASH_FULL)
			.doesNotContain(HASH_NORMAL.substring(7))
			.doesNotContain(HASH_FULL.substring(7));
	}

	@Test
	void itCountsTowardTheRateLimitLikeAWrongPassword() throws Exception {
		for (int i = 0; i < 4; i++) {
			assertThat(postLogin("wrong").getStatus()).isEqualTo(401);
		}
		assertThat(postLogin(SAME_PASSWORD).getStatus()).isEqualTo(401);
		// five failures: blocked now
		assertThat(postLogin(SAME_PASSWORD).getStatus()).isEqualTo(429);
		assertThat(postLogin("wrong").getStatus()).isEqualTo(429);
	}

}
