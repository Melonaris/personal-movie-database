package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.whole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The backend serves both builds of the Angular app from one origin (docs/architecture.md → "Normal and full build"):
 * the same URLs for everyone, the full build only for a full session, the normal build (with the login page) for
 * everyone else; a full-build file answers a non-full request exactly like an unknown path; {@code /api/**} is never
 * shadowed. The test classpath has stand-in builds in {@code src/test/resources/frontend/}: {@code main-NORMAL01.js}
 * only in the normal one, {@code main-FULL0001.js} only in the full one, {@code chunk-SHARED01.js} (the same bytes)
 * in both.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class FrontendServingTest {

	static final String[] CLIENT_ROUTES = { "/index.html", "/search", "/login", "/entries/" + UUID.randomUUID(),
			"/entries/" + UUID.randomUUID() + "/refresh" };

	static final String IF_MODIFIED_SINCE = "Thu, 01 Jan 2026 00:00:00 GMT";

	@Autowired
	MockMvc mvc;

	Cookie normal;

	Cookie full;

	@BeforeEach
	void login() throws Exception {
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
	}

	/** The request with the session cookie, if any. */
	private MockHttpServletResponse call(MockHttpServletRequestBuilder request, Cookie session) throws Exception {
		if (session != null) {
			request.cookie(session);
		}
		return mvc.perform(request).andReturn().getResponse();
	}

	private MockHttpServletResponse fetch(String path, Cookie session) throws Exception {
		return call(get(path), session);
	}

	@Test
	void clientRoutesServeTheNormalIndexToNormalSessions() throws Exception {
		for (String path : CLIENT_ROUTES) {
			MockHttpServletResponse r = fetch(path, normal);
			assertThat(r.getStatus()).as(path).isEqualTo(200);
			assertThat(r.getContentAsString()).as(path).contains("normal-index-marker").doesNotContain("full");
			assertThat(r.getHeader("Cache-Control")).as(path).isEqualTo("no-store");
		}
	}

	/** The login is in front of the app: without a session there is no page to show. */
	@Test
	void withoutASessionNoFileIsServed() throws Exception {
		for (String path : List.of("/", "/index.html", "/search", "/main-NORMAL01.js", "/main-FULL0001.js", "/favicon.ico",
				"/main-MISSING.js")) {
			MockHttpServletResponse r = fetch(path, null);
			assertThat(r.getStatus()).as(path).isEqualTo(401);
			assertThat(r.getContentAsString()).as(path).isEmpty();
		}
	}

	@Test
	void clientRoutesServeTheFullIndexToFullSessions() throws Exception {
		for (String path : CLIENT_ROUTES) {
			MockHttpServletResponse r = fetch(path, full);
			assertThat(r.getStatus()).as(path).isEqualTo(200);
			assertThat(r.getContentAsString()).as(path).contains("full-index-marker");
			assertThat(r.getHeader("Cache-Control")).as(path).isEqualTo("no-store");
		}
	}

	/** MockMvc doesn't follow forwards; the forwarded {@code /index.html} is the session's (see the tests above). */
	@Test
	void theRootIsForwardedToIndexHtml() throws Exception {
		for (Cookie session : List.of(normal, full)) {
			MockHttpServletResponse r = fetch("/", session);
			assertThat(r.getStatus()).isEqualTo(200);
			assertThat(r.getForwardedUrl()).isEqualTo("/index.html");
		}
	}

	@Test
	void theBuildIsChosenPerRequestAndNeverCachedAcrossSessions() throws Exception {
		assertThat(fetch("/search", full).getContentAsString()).contains("full-index-marker");
		assertThat(fetch("/search", normal).getContentAsString()).contains("normal-index-marker");
		assertThat(fetch("/main-FULL0001.js", full).getStatus()).isEqualTo(200);
		assertThat(fetch("/main-FULL0001.js", normal).getStatus()).isEqualTo(404);
		assertThat(fetch("/search", normal).getContentAsString()).contains("normal-index-marker");
	}

	@Test
	void aFullBuildFileAnswersANormalSessionExactlyLikeAnUnknownPath() throws Exception {
		MockHttpServletResponse fullOnly = fetch("/main-FULL0001.js", normal);
		assertThat(fullOnly.getStatus()).isEqualTo(404);
		assertThat(fullOnly.getContentAsString()).isEmpty();
		assertThat(whole(fullOnly)).isEqualTo(whole(fetch("/main-UNKNOWN1.js", normal)));
		assertThat(whole(call(head("/main-FULL0001.js"), normal)))
			.isEqualTo(whole(call(head("/main-UNKNOWN1.js"), normal)));
		// also with a validator a browser could send
		assertThat(whole(call(get("/main-FULL0001.js").header("If-Modified-Since", IF_MODIFIED_SINCE), normal)))
			.isEqualTo(whole(call(get("/main-UNKNOWN1.js").header("If-Modified-Since", IF_MODIFIED_SINCE), normal)));
		// the stand-in really is there for a full session
		assertThat(fetch("/main-FULL0001.js", full).getContentAsString()).contains("full-main-marker");
	}

	@Test
	void everythingAFullSessionGetsIsNoStore() throws Exception {
		for (String path : new String[] { "/main-FULL0001.js", "/chunk-SHARED01.js", "/favicon.ico", "/search" }) {
			MockHttpServletResponse r = fetch(path, full);
			assertThat(r.getStatus()).as(path).isEqualTo(200);
			assertThat(r.getHeader("Cache-Control")).as(path).isEqualTo("no-store");
		}
		// a file only the normal build has doesn't exist for a full session (its index never names it)
		assertThat(fetch("/main-NORMAL01.js", full).getStatus()).isEqualTo(404);
	}

	@Test
	void theNormalBuildsHashedFilesAreImmutableAndOtherFilesRevalidate() throws Exception {
		MockHttpServletResponse main = fetch("/main-NORMAL01.js", normal);
		assertThat(main.getStatus()).isEqualTo(200);
		assertThat(main.getContentAsString()).contains("normal-main-marker");
		assertThat(main.getHeader("Cache-Control")).isEqualTo("max-age=31536000, immutable");
		MockHttpServletResponse shared = fetch("/chunk-SHARED01.js", normal);
		assertThat(shared.getHeader("Cache-Control")).isEqualTo("max-age=31536000, immutable");
		assertThat(shared.getContentAsString()).isEqualTo(fetch("/chunk-SHARED01.js", full).getContentAsString());
		assertThat(fetch("/favicon.ico", normal).getHeader("Cache-Control")).isEqualTo("no-cache");
	}

	@Test
	void anUnknownApiPathIsTheBare404WithASessionAnd401Without() throws Exception {
		for (Cookie session : List.of(normal, full)) {
			MockHttpServletResponse r = fetch("/api/unknown", session);
			assertThat(r.getStatus()).isEqualTo(404);
			assertThat(r.getContentAsString()).isEmpty();
			assertThat(fetch("/api/entries/" + UUID.randomUUID() + "/nothing", session).getStatus()).isEqualTo(404);
		}
		assertThat(fetch("/api/unknown", null).getStatus()).isEqualTo(401);
		assertThat(fetch("/api", null).getStatus()).isEqualTo(401);
	}

	@Test
	void aMissingFileIsA404NotIndexHtml() throws Exception {
		for (Cookie session : List.of(normal, full)) {
			MockHttpServletResponse r = fetch("/main-MISSING.js", session);
			assertThat(r.getStatus()).isEqualTo(404);
			assertThat(r.getContentAsString()).doesNotContain("index-marker");
		}
	}

	@Test
	void realApiEndpointsStillWorkAndStillNeedASession() throws Exception {
		assertThat(fetch("/api/fields", null).getStatus()).isEqualTo(401);
		assertThat(fetch("/api/fields", normal).getStatus()).isEqualTo(200);
	}

	@Test
	void postingToAClientSideRouteIsNotAnApiWrite() throws Exception {
		int status = call(post("/search"), normal).getStatus();
		assertThat(status).isIn(404, 405);
	}

}
