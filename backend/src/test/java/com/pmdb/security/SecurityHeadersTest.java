package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.pmdb.TestcontainersConfiguration;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The security headers ({@code SecurityConfig}, step 16, plan.md → Feature 7 "Security headers") on the built
 * frontend, an API answer, a 401 and a 400: only YouTube's no-cookie embed origin may be framed (Instagram's was
 * allowed from step 30 to 30.10), nothing may frame the app, and the referrer is the origin only.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SecurityHeadersTest {

	static final String CSP = "frame-src https://www.youtube-nocookie.com; frame-ancestors 'none'; object-src 'none'; base-uri 'self'";

	@Autowired
	MockMvc mvc;

	private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request).andReturn().getResponse();
	}

	private static void assertHeaders(MockHttpServletResponse r, int status) {
		assertThat(r.getStatus()).isEqualTo(status);
		assertThat(r.getHeaders("Content-Security-Policy")).containsExactly(CSP);
		assertThat(r.getHeaders("X-Frame-Options")).containsExactly("DENY");
		assertThat(r.getHeaders("Referrer-Policy")).containsExactly("strict-origin-when-cross-origin");
	}

	@Test
	void theOnlyFrameSourceIsYouTubesNoCookieOrigin() throws Exception {
		String csp = call(get("/").cookie(AuthTestSupport.normal(mvc))).getHeader("Content-Security-Policy");
		assertThat(csp).isNotNull();
		String frameSrc = null;
		for (String directive : csp.split(";")) {
			if (directive.strip().startsWith("frame-src ")) {
				assertThat(frameSrc).as("one frame-src").isNull();
				frameSrc = directive.strip();
			}
		}
		assertThat(frameSrc).isNotNull();
		assertThat(frameSrc.split(" +")).containsExactly("frame-src", "https://www.youtube-nocookie.com");
		assertThat(csp).doesNotContain("child-src").doesNotContain("default-src").doesNotContain("*");
	}

	@Test
	void theFrontendHasTheHeaders() throws Exception {
		Cookie normal = AuthTestSupport.normal(mvc);
		assertHeaders(call(get("/").cookie(normal)), 200);
		assertHeaders(call(get("/entries/x").cookie(normal)), 200);
		assertHeaders(call(get("/")), 401);
		Cookie full = AuthTestSupport.full(mvc);
		assertHeaders(call(get("/index.html").cookie(full)), 200);
	}

	@Test
	void theApiHasTheHeaders() throws Exception {
		Cookie normal = AuthTestSupport.normal(mvc);
		assertHeaders(call(get("/api/fields").cookie(normal)), 200);
		assertHeaders(call(get("/api/fields")), 401);
		assertHeaders(call(get("/api/entries/not-a-uuid").cookie(normal)), 400);
	}

}
