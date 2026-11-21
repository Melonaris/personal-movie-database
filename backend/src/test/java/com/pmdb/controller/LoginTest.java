package com.pmdb.controller;

import static com.pmdb.security.AuthTestSupport.FULL_PASSWORD;
import static com.pmdb.security.AuthTestSupport.NORMAL_PASSWORD;
import static com.pmdb.security.AuthTestSupport.loginJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.entity.AuthSession;
import com.pmdb.repository.AuthSessionRepository;
import com.pmdb.security.AuthTestSupport;
import com.pmdb.security.SessionCookie;
import com.pmdb.service.AuthService;
import com.pmdb.service.LoginRateLimiter;
import com.pmdb.service.SessionTokens;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/** Login, cookie, session rows, expiry, cleanup, rate limit, timing. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class LoginTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	AuthService login;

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

	@Test
	void bothPasswordsGetTheSameKindOfResponse() throws Exception {
		MockHttpServletResponse normal = postLogin(NORMAL_PASSWORD);
		MockHttpServletResponse full = postLogin(FULL_PASSWORD);
		for (MockHttpServletResponse r : List.of(normal, full)) {
			assertThat(r.getStatus()).isEqualTo(204);
			assertThat(r.getContentAsString()).isEmpty();
		}
		String normalCookie = normal.getHeader(HttpHeaders.SET_COOKIE);
		String fullCookie = full.getHeader(HttpHeaders.SET_COOKIE);
		// same header apart from the random token value
		String token1 = normal.getCookie(SessionCookie.NAME).getValue();
		String token2 = full.getCookie(SessionCookie.NAME).getValue();
		assertThat(normalCookie.replace(token1, "T")).isEqualTo(fullCookie.replace(token2, "T"));
		assertThat(token1).hasSameSizeAs(token2);
		assertThat(normal.getHeaderNames()).containsExactlyInAnyOrderElementsOf(full.getHeaderNames());
	}

	@Test
	void cookieIsHttpOnlySecureStrictAndABrowserSessionCookie() throws Exception {
		String header = postLogin(NORMAL_PASSWORD).getHeader(HttpHeaders.SET_COOKIE);
		assertThat(header).startsWith(SessionCookie.NAME + "=")
			.contains("HttpOnly")
			.contains("Secure")
			.contains("SameSite=Strict")
			.contains("Path=/")
			.doesNotContain("Max-Age")
			.doesNotContain("Expires");
	}

	@Test
	void sessionRowStoresOnlyTheHashAndTheScope() throws Exception {
		String normalToken = postLogin(NORMAL_PASSWORD).getCookie(SessionCookie.NAME).getValue();
		String fullToken = postLogin(FULL_PASSWORD).getCookie(SessionCookie.NAME).getValue();
		AuthSession n = sessions.findById(SessionTokens.hash(normalToken)).orElseThrow();
		AuthSession f = sessions.findById(SessionTokens.hash(fullToken)).orElseThrow();
		assertThat(n.isFullAccess()).isFalse();
		assertThat(f.isFullAccess()).isTrue();
		assertThat(jdbc.queryForObject("select count(*) from auth_session where token_hash in (?, ?)", Integer.class,
				normalToken, fullToken)).isZero();
		// fixed 8 hours from login
		assertThat(lastsEightHours(n)).isTrue();
		assertThat(lastsEightHours(f)).isTrue();
	}

	private static boolean lastsEightHours(AuthSession s) {
		return s.getExpiresAt().equals(s.getCreatedAt().plus(8, ChronoUnit.HOURS));
	}

	@Test
	void wrongPasswordGetsABare401AndNoSession() throws Exception {
		MockHttpServletResponse r = postLogin("wrong");
		assertThat(r.getStatus()).isEqualTo(401);
		assertThat(r.getContentAsString()).isEmpty();
		assertThat(r.getHeader(HttpHeaders.SET_COOKIE)).isNull();
		assertThat(sessions.count()).isZero();
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void tooManyFailuresAreRateLimited() throws Exception {
		for (int i = 0; i < 5; i++) {
			assertThat(postLogin("wrong").getStatus()).isEqualTo(401);
		}
		// blocked now, even with the right password
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginJson(NORMAL_PASSWORD)))
			.andExpect(status().isTooManyRequests())
			.andExpect(content().string(""));
		assertThat(sessions.count()).isZero();
		rateLimiter.reset();
		assertThat(postLogin(NORMAL_PASSWORD).getStatus()).isEqualTo(204);
	}

	@Test
	void successClearsEarlierFailures() throws Exception {
		for (int i = 0; i < 4; i++) {
			postLogin("wrong");
		}
		assertThat(postLogin(FULL_PASSWORD).getStatus()).isEqualTo(204);
		for (int i = 0; i < 4; i++) {
			assertThat(postLogin("wrong").getStatus()).isEqualTo(401);
		}
	}

	@Test
	void logoutDeletesTheSessionRowAndClearsTheCookie() throws Exception {
		var cookie = AuthTestSupport.normal(mvc);
		assertThat(sessions.count()).isEqualTo(1);
		MockHttpServletResponse r = mvc.perform(post("/api/auth/logout").cookie(cookie)).andReturn().getResponse();
		assertThat(r.getStatus()).isEqualTo(204);
		assertThat(r.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
		assertThat(sessions.count()).isZero();
		assertThat(login.find(cookie.getValue())).isEmpty();
	}

	@Test
	void aNewLoginReplacesTheBrowsersOldSession() throws Exception {
		var old = AuthTestSupport.normal(mvc);
		mvc.perform(post("/api/auth/login").cookie(old)
			.contentType(MediaType.APPLICATION_JSON)
			.content(loginJson(FULL_PASSWORD))).andExpect(status().isNoContent());
		assertThat(login.find(old.getValue())).isEmpty();
		assertThat(sessions.count()).isEqualTo(1);
	}

	@Test
	void expiredSessionsAreNotFoundAndGetCleanedUp() {
		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		sessions.save(new AuthSession(SessionTokens.hash("old"), true, now.minus(9, ChronoUnit.HOURS),
				now.minus(1, ChronoUnit.HOURS)));
		sessions.save(new AuthSession(SessionTokens.hash("fresh"), true, now, now.plus(8, ChronoUnit.HOURS)));
		assertThat(login.find("old")).isEmpty();
		assertThat(login.find("fresh")).isPresent();

		assertThat(login.deleteExpired()).isEqualTo(1);
		assertThat(sessions.findById(SessionTokens.hash("old"))).isEmpty();
		assertThat(sessions.findById(SessionTokens.hash("fresh"))).isPresent();
	}

	/**
	 * A sanity check that the normal and the full login take about the same time. The real guarantee is structural:
	 * {@code AuthServiceUnitTest.everyLoginChecksBothHashes}. A wrong password is not compared: it skips the session
	 * insert and the delete of the old session, so it is cheaper by construction, and it reveals nothing about the mode.
	 * <p>
	 * Each attempt warms up, then runs 30 rounds that alternate which password goes first (so a load spike or a
	 * "second call is faster" effect hits both) and judges each login by its fastest run, which is the least disturbed
	 * by other work on the machine. The ratio is pure machine noise in a full run (review R56), so up to three attempts
	 * are made and the test fails with the last attempt's numbers.
	 */
	@Test
	void bothLoginsHaveSimilarTiming() {
		double ratio = 0;
		String numbers = "";
		for (int attempt = 0; attempt < 3; attempt++) {
			for (int i = 0; i < 3; i++) { // warm up
				login.login(NORMAL_PASSWORD);
				login.login(FULL_PASSWORD);
			}
			long normal = Long.MAX_VALUE;
			long full = Long.MAX_VALUE;
			for (int i = 0; i < 30; i++) {
				if (i % 2 == 0) {
					normal = Math.min(normal, time(() -> login.login(NORMAL_PASSWORD).orElseThrow()));
					full = Math.min(full, time(() -> login.login(FULL_PASSWORD).orElseThrow()));
				}
				else {
					full = Math.min(full, time(() -> login.login(FULL_PASSWORD).orElseThrow()));
					normal = Math.min(normal, time(() -> login.login(NORMAL_PASSWORD).orElseThrow()));
				}
			}
			ratio = (double) Math.max(normal, full) / Math.min(normal, full);
			numbers = "attempt %d: fastest normal %d ns, fastest full %d ns".formatted(attempt + 1, normal, full);
			if (ratio < 1.3) {
				return;
			}
		}
		assertThat(ratio).as(numbers).isLessThan(1.3);
	}

	private static long time(Supplier<String> run) {
		long start = System.nanoTime();
		run.get();
		return System.nanoTime() - start;
	}

}
