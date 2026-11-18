package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.entity.AuthSession;
import com.pmdb.repository.AuthSessionRepository;
import com.pmdb.service.AuthService;
import com.pmdb.service.SessionTokens;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/** The cookie → session lookup in front of every request; sessions expire 8 hours after login and on logout. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SessionAuthFilterTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	AuthSessionRepository sessions;

	@Test
	void withoutACookieEverythingIsABare401() throws Exception {
		for (String url : new String[] { "/api/auth/session", "/api/fields", "/api/entries", "/api/nothing-here" }) {
			mvc.perform(get(url)).andExpect(status().isUnauthorized()).andExpect(content().string(""));
		}
	}

	@Test
	void aValidCookieAuthenticates() throws Exception {
		mvc.perform(get("/api/auth/session").cookie(AuthTestSupport.normal(mvc))).andExpect(status().isNoContent());
		mvc.perform(get("/api/auth/session").cookie(AuthTestSupport.full(mvc))).andExpect(status().isNoContent());
	}

	@Test
	void sessionCheckLooksTheSameInBothModes() throws Exception {
		MockHttpServletResponse normal = mvc.perform(get("/api/auth/session").cookie(AuthTestSupport.normal(mvc)))
			.andReturn()
			.getResponse();
		MockHttpServletResponse full = mvc.perform(get("/api/auth/session").cookie(AuthTestSupport.full(mvc)))
			.andReturn()
			.getResponse();
		assertThat(normal.getStatus()).isEqualTo(full.getStatus());
		assertThat(normal.getContentAsString()).isEqualTo(full.getContentAsString()).isEmpty();
		assertThat(normal.getHeaderNames()).containsExactlyInAnyOrderElementsOf(full.getHeaderNames());
	}

	@Test
	void anUnknownTokenIsRejected() throws Exception {
		mvc.perform(get("/api/auth/session").cookie(new Cookie(SessionCookie.NAME, SessionTokens.newToken())))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void aSessionOlderThanEightHoursIsRejected() throws Exception {
		String token = SessionTokens.newToken();
		Instant created = Instant.now().minus(8, ChronoUnit.HOURS).minus(1, ChronoUnit.MINUTES);
		sessions.save(new AuthSession(SessionTokens.hash(token), true, created, created.plus(AuthService.SESSION_LENGTH)));
		mvc.perform(get("/api/auth/session").cookie(new Cookie(SessionCookie.NAME, token)))
			.andExpect(status().isUnauthorized());

		String young = SessionTokens.newToken();
		Instant recent = Instant.now().minus(7, ChronoUnit.HOURS).minus(59, ChronoUnit.MINUTES);
		sessions.save(new AuthSession(SessionTokens.hash(young), true, recent, recent.plus(AuthService.SESSION_LENGTH)));
		mvc.perform(get("/api/auth/session").cookie(new Cookie(SessionCookie.NAME, young)))
			.andExpect(status().isNoContent());
	}

	@Test
	void logoutInvalidatesTheSession() throws Exception {
		Cookie cookie = AuthTestSupport.normal(mvc);
		mvc.perform(get("/api/auth/session").cookie(cookie)).andExpect(status().isNoContent());
		mvc.perform(post("/api/auth/logout").cookie(cookie)).andExpect(status().isNoContent());
		mvc.perform(get("/api/auth/session").cookie(cookie)).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/fields").cookie(cookie)).andExpect(status().isUnauthorized());
	}

}
