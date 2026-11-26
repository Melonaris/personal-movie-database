package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.model.properties.RankingProperties;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The round token (step 23.4, plan.md → Feature 14 "Closest readings"): bound to the session, signed with the server
 * secret, 24 hours valid, and nothing in it but the round id, the entries and the issue time.
 */
class RoundTokensTest {

	static final String SECRET = "unit-test-ranking-token-secret-0123456789";

	final RoundTokens tokens = new RoundTokens(new RankingProperties(SECRET));

	final RoundTokens.Round round = new RoundTokens.Round(UUID.randomUUID(),
			Stream.generate(UUID::randomUUID).limit(5).toList());

	final Instant now = Instant.parse("2026-11-26T12:00:00Z");

	final String session = SessionTokens.newToken();

	@Test
	void aTokenVerifiesInItsSessionAndGivesTheRoundBack() {
		String token = tokens.issue(round, now, session);
		assertThat(tokens.verify(token, session, now)).contains(round);
		assertThat(tokens.verify(token, session, now.plus(RoundTokens.MAX_AGE))).contains(round);
		// the same secret on another start of the app (the secret is all the state there is)
		assertThat(new RoundTokens(new RankingProperties(SECRET)).verify(token, session, now)).contains(round);
	}

	@Test
	void anotherSessionExpiryOrTheFutureAreRefused() {
		String token = tokens.issue(round, now, session);
		assertThat(tokens.verify(token, SessionTokens.newToken(), now)).isEmpty();
		assertThat(tokens.verify(token, null, now)).isEmpty();
		assertThat(tokens.verify(token, session, now.plus(RoundTokens.MAX_AGE).plusSeconds(1))).isEmpty();
		assertThat(tokens.verify(token, session, now.minus(Duration.ofMinutes(2)))).isEmpty();
		assertThat(new RoundTokens(new RankingProperties(SECRET + "x")).verify(token, session, now)).isEmpty();
	}

	@Test
	void anyChangedCharacterAndGarbageAreRefused() {
		String token = tokens.issue(round, now, session);
		for (int i = 0; i < token.length(); i++) {
			char c = token.charAt(i);
			String changed = token.substring(0, i) + (c == 'A' ? 'B' : 'A') + token.substring(i + 1);
			assertThat(tokens.verify(changed, session, now)).as("character " + i).isEmpty();
		}
		int dot = token.indexOf('.');
		for (String garbage : List.of("", ".", "x", "x.y", token + ".", token.substring(0, dot),
				token.substring(dot), token + token, "%%%." + token.substring(dot + 1),
				token.substring(0, dot) + "." + token.substring(0, dot), "a".repeat(600))) {
			assertThat(tokens.verify(garbage, session, now)).as(garbage).isEmpty();
		}
		assertThat(tokens.verify(null, session, now)).isEmpty();
	}

	@Test
	void theTokenNamesNoModeNoUserAndNoHiddenFlag() {
		String token = tokens.issue(round, now, session);
		String payload = new String(Base64.getUrlDecoder().decode(token.substring(0, token.indexOf('.'))),
				StandardCharsets.ISO_8859_1);
		assertThat(payload).doesNotContainIgnoringCase("full")
			.doesNotContainIgnoringCase("normal")
			.doesNotContainIgnoringCase("hidden")
			.doesNotContainIgnoringCase("mode");
		assertThat(token).doesNotContain(session).doesNotContain(SessionTokens.hash(session));
		// two rounds with the same entries are two different tokens (the round id)
		RoundTokens.Round again = new RoundTokens.Round(UUID.randomUUID(), round.entryIds());
		assertThat(tokens.issue(again, now, session)).isNotEqualTo(token);
	}

	@Test
	void theStartupCheckRefusesAMissingOrShortSecretWithoutPrintingIt() {
		for (String bad : new String[] { null, "", "   " }) {
			assertThatThrownBy(() -> new RoundTokens(new RankingProperties(bad)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("APP_RANKING_TOKEN_SECRET is missing");
		}
		String shortSecret = "short-secret-of-31-characters!!";
		assertThat(shortSecret).hasSize(RoundTokens.MIN_SECRET_LENGTH - 1);
		assertThatThrownBy(() -> new RoundTokens(new RankingProperties(shortSecret)))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("APP_RANKING_TOKEN_SECRET is too short")
			.message()
			.doesNotContain(shortSecret);
		assertThat(new RankingProperties(SECRET).toString()).doesNotContain(SECRET);
	}

}
