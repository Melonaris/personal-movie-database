package com.pmdb.config;

import com.pmdb.model.properties.SsoProperties;
import com.pmdb.security.SsoToken;
import com.pmdb.security.SsoTokenFilter;
import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Security: no login of its own. The app runs behind the single sign-on (docs/architecture.md → "Login"): the reverse
 * proxy sends the SSO service's token with every request, and {@link SsoTokenFilter} turns it into the session. Without
 * a valid token every path, the frontend's files included, answers a bare 401; only {@code /version.json} and
 * {@code GET /_sso/theme.css} (the colour hue, {@code ThemeController}) are open.
 * <p>
 * CSRF tokens are on (a cookie the frontend sends back as a header): the proxy adds the token to every request that has
 * the SSO service's cookie, and the browser sends that cookie from the sibling sites too.
 * <p>
 * Security headers (step 16) go on every response, the built frontend and {@code /api} alike: {@link #CONTENT_SECURITY_POLICY},
 * {@code X-Frame-Options: DENY} and {@code Referrer-Policy: strict-origin-when-cross-origin}.
 */
@Configuration
public class SecurityConfig {

	/**
	 * The only origins the app may frame, in this order (the frontend's copy, {@code EMBED_ORIGINS} in
	 * {@code utils/embed-origins.ts}, has the same): YouTube's no-cookie player (the trailer overlay, step 16, and the
	 * shorts player, step 30, plan.md → Feature 22). Dailymotion trailers open Dailymotion's own page in a new tab
	 * (step 29.7, plan.md → Feature 21), so nothing of Dailymotion is framed.
	 */
	public static final List<String> EMBED_FRAME_ORIGINS = List.of("https://www.youtube-nocookie.com");

	/**
	 * Restricts frames, plugins and {@code <base>} only; scripts, styles, fonts and pictures load as before (a full CSP
	 * would need nonces for Angular's inline styles; plan.md → Feature 7).
	 */
	public static final String CONTENT_SECURITY_POLICY = "frame-src " + String.join(" ", EMBED_FRAME_ORIGINS)
			+ "; frame-ancestors 'none'; object-src 'none'; base-uri 'self'";

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder decoder) throws Exception {
		http.addFilterBefore(new SsoTokenFilter(decoder), AnonymousAuthenticationFilter.class)
			.csrf(c -> c.spa())
			.formLogin(f -> f.disable())
			.httpBasic(b -> b.disable())
			.logout(l -> l.disable())
			.requestCache(r -> r.disable())
			.anonymous(a -> a.disable())
			// no session on the server: the login is the request's token. Not `STATELESS`: that takes every request for a new
			// login and replaces the CSRF token each time, so requests that run side by side would spoil each other's
			.securityContext(c -> c.securityContextRepository(new RequestAttributeSecurityContextRepository()))
			.sessionManagement(s -> s.disable())
			// step 16 (plan.md → Feature 7 "Security headers"): only the YouTube no-cookie player may be framed, nothing
			// may frame the app, and only the origin goes out as referrer (the player needs it)
			.headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives(CONTENT_SECURITY_POLICY))
				.frameOptions(f -> f.deny())
				.referrerPolicy(r -> r.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
			.exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.authorizeHttpRequests(a -> a
				// dispatches of requests that already passed the checks: Boot's generic error body, "/" to index.html
				.dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD)
				.permitAll()
				.requestMatchers("/version.json")
				.permitAll()
				.requestMatchers(HttpMethod.GET, "/_sso/theme.css")
				.permitAll()
				.anyRequest()
				.authenticated());
		return http.build();
	}

	/** Checks a token's signature with the SSO service's public keys (loaded on the first request) and what it says. */
	@Bean
	JwtDecoder jwtDecoder(SsoProperties sso) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(sso.jwksUri())
			.jwsAlgorithm(SignatureAlgorithm.ES256)
			.build();
		decoder.setJwtValidator(SsoToken.validator(sso));
		return decoder;
	}

}
