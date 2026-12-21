package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.nimbusds.jose.jwk.JWKSet;
import com.pmdb.TestcontainersConfiguration;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The demo's own login, through the app's real token check. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DemoSsoFilterTest {

	@Autowired
	MockMvc mvc;

	/** The tests' key server stands in for {@code /dev/jwks.json}: publish the key that one answers. */
	@BeforeEach
	void publishTheDemosKey() throws Exception {
		JWKSet keys = JWKSet.parse(call(get("/dev/jwks.json")).getContentAsString());
		assertThat(keys.getKeys()).hasSize(1).noneMatch(key -> key.isPrivate());
		AuthTestSupport.publish(keys.getKeys().getFirst());
	}

	private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request).andReturn().getResponse();
	}

	private Cookie login(String password) throws Exception {
		MockHttpServletResponse r = call(post("/dev/login").param("password", password).param("rd", "/tags?q=a"));
		assertThat(r.getStatus()).isEqualTo(303);
		assertThat(r.getHeader("Location")).isEqualTo("/tags?q=a");
		Cookie cookie = r.getCookie(DemoSsoFilter.COOKIE);
		assertThat(cookie.isHttpOnly()).isTrue();
		return cookie;
	}

	private String build(Cookie session) throws Exception {
		MockHttpServletResponse r = call(get("/api/version").cookie(session));
		assertThat(r.getStatus()).isEqualTo(200);
		return r.getHeader(SsoTokenFilter.BUILD_HEADER);
	}

	@Test
	void thePasswordDecidesTheMode() throws Exception {
		assertThat(build(login("demo-normal"))).isEqualTo(SsoTokenFilter.NORMAL_BUILD_ID);
		assertThat(build(login("demo-full"))).isEqualTo(SsoTokenFilter.FULL_BUILD_ID);
	}

	@Test
	void anyOtherPasswordStaysOnTheLoginPage() throws Exception {
		for (String wrong : List.of("", "wrong-password", "DEMO-FULL")) {
			MockHttpServletResponse r = call(post("/dev/login").param("password", wrong));
			assertThat(r.getStatus()).as(wrong).isEqualTo(401);
			assertThat(r.getContentAsString()).contains("Wrong password.");
			assertThat(r.getCookie(DemoSsoFilter.COOKIE)).isNull();
		}
	}

	@Test
	void aPageWithoutASessionLeadsToTheLoginAndAnApiCallIsA401() throws Exception {
		MockHttpServletResponse page = call(get("/tags?q=a").accept("text/html"));
		assertThat(page.getStatus()).isEqualTo(303);
		assertThat(page.getHeader("Location")).startsWith("/dev/login?rd=%2Ftags");
		assertThat(call(get("/api/fields").accept("text/html")).getStatus()).isEqualTo(401);
		assertThat(call(get("/api/fields").cookie(new Cookie(DemoSsoFilter.COOKIE, "unknown"))).getStatus()).isEqualTo(401);
	}

	@Test
	void theLoginLeadsToThisSiteOnly() throws Exception {
		for (String elsewhere : List.of("https://evil.example", "//evil.example", "/\\evil.example", "/dev/login", "x")) {
			assertThat(call(post("/dev/login").param("password", "demo-normal").param("rd", elsewhere)).getHeader("Location"))
				.as(elsewhere)
				.isEqualTo("/");
		}
		assertThat(call(get("/dev/login").param("rd", "/\"><script>")).getContentAsString()).doesNotContain("<script>");
	}

	@Test
	void leaveFullKeepsTheSessionAndLogoutEndsIt() throws Exception {
		Cookie session = login("demo-full");
		MockHttpServletResponse left = call(
				post("/_sso/leave-full").cookie(session).header("Referer", "http://localhost/people/x"));
		assertThat(left.getStatus()).isEqualTo(303);
		assertThat(left.getHeader("Location")).isEqualTo("/people/x");
		assertThat(build(session)).isEqualTo(SsoTokenFilter.NORMAL_BUILD_ID);

		assertThat(call(post("/_sso/logout").cookie(session)).getHeader("Location")).startsWith("/dev/login");
		assertThat(call(get("/api/version").cookie(session)).getStatus()).isEqualTo(401);
	}

	/** The Demo menu's "Expire session": only the session that asked ends, the next request is the bare 401. */
	@Test
	void expireEndsTheCurrentSessionOnly() throws Exception {
		Cookie other = login("demo-normal");
		for (String password : List.of("demo-normal", "demo-full")) {
			Cookie session = login(password);
			MockHttpServletResponse r = call(post("/api/demo/session/expire").cookie(session));
			assertThat(r.getStatus()).isEqualTo(204);
			assertThat(r.getContentAsString()).isEmpty();
			MockHttpServletResponse next = call(get("/api/entries").cookie(session));
			assertThat(next.getStatus()).isEqualTo(401);
			assertThat(next.getContentAsString()).isEmpty();
			assertThat(call(post("/api/demo/session/expire").cookie(session)).getStatus()).isEqualTo(401);
		}
		assertThat(build(other)).isEqualTo(SsoTokenFilter.NORMAL_BUILD_ID);
	}

}
