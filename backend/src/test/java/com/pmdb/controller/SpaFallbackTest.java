package com.pmdb.controller;

import static com.pmdb.security.AuthTestSupport.normal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.pmdb.TestcontainersConfiguration;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The backend also serves the built Angular app (one origin). Client-side routes answer with index.html without a
 * session (the login page is part of the app); {@code /api/**} is never shadowed. The test classpath has a stand-in
 * {@code static/index.html}.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SpaFallbackTest {

	@Autowired
	MockMvc mvc;

	private MockHttpServletResponse call(String path, Cookie... cookie) throws Exception {
		var request = get(path);
		if (cookie.length > 0) {
			request.cookie(cookie);
		}
		return mvc.perform(request).andReturn().getResponse();
	}

	@Test
	void theRootAndClientSideRoutesAnswerWithIndexHtmlWithoutASession() throws Exception {
		for (String path : new String[] { "/search", "/entries/" + UUID.randomUUID(),
				"/entries/" + UUID.randomUUID() + "/refresh", "/login" }) {
			MockHttpServletResponse r = call(path);
			assertThat(r.getStatus()).as(path).isEqualTo(200);
			assertThat(r.getContentAsString()).as(path).contains("spa-index-marker");
		}
	}

	@Test
	void theRootIsForwardedToIndexHtmlByTheWelcomePage() throws Exception {
		MockHttpServletResponse r = call("/");
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(r.getForwardedUrl()).isEqualTo("index.html");
	}

	@Test
	void indexHtmlIsNotCachedWithoutRevalidation() throws Exception {
		assertThat(call("/search").getHeader("Cache-Control")).contains("no-cache");
	}

	@Test
	void anUnknownApiPathIsTheBare404WithASessionAnd401Without() throws Exception {
		MockHttpServletResponse withSession = call("/api/unknown", normal(mvc));
		assertThat(withSession.getStatus()).isEqualTo(404);
		assertThat(withSession.getContentAsString()).isEmpty();
		assertThat(call("/api/entries/" + UUID.randomUUID() + "/nothing", normal(mvc)).getStatus()).isEqualTo(404);
		assertThat(call("/api/unknown").getStatus()).isEqualTo(401);
		assertThat(call("/api").getStatus()).isEqualTo(401);
	}

	@Test
	void aMissingFileIsA404NotIndexHtml() throws Exception {
		MockHttpServletResponse r = call("/main-MISSING.js");
		assertThat(r.getStatus()).isEqualTo(404);
		assertThat(r.getContentAsString()).doesNotContain("spa-index-marker");
	}

	@Test
	void realApiEndpointsStillWorkAndStillNeedASession() throws Exception {
		assertThat(call("/api/fields").getStatus()).isEqualTo(401);
		assertThat(call("/api/fields", normal(mvc)).getStatus()).isEqualTo(200);
	}

	@Test
	void postingToAClientSideRouteIsNotAnApiWrite() throws Exception {
		int status = mvc.perform(post("/search")).andReturn().getResponse().getStatus();
		assertThat(status).isIn(404, 405);
	}

}
