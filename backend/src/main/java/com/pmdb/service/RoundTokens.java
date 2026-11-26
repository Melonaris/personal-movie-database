package com.pmdb.service;

import com.pmdb.model.properties.RankingProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * The round token (step 23.4, plan.md → Feature 14 "Closest readings"; ranking-spec.md section 3): what the server
 * needs to accept a submitted round without storing picked rounds. A token is {@code payload.signature}, both
 * base64url without padding:
 * <ul>
 * <li>payload: a version byte, the {@code round_id}, the 5 entry ids (display order) and the issue time (epoch
 * seconds). No mode, user or {@code hidden}: a normal session learns nothing from it that the round's response
 * doesn't already say.</li>
 * <li>signature: HMAC-SHA256 with {@code APP_RANKING_TOKEN_SECRET} over the payload and the SHA-256 of the session
 * token ({@link SessionTokens#hash}). So a token only verifies in the session it was issued in: another session, and
 * after a mode switch (a new login, so a new session) the same round, are refused (spec 15.3 "a round belongs to its
 * mode").</li>
 * </ul>
 * {@link #verify} answers only "valid" (the round) or "not valid" (empty), never why.
 * <p>
 * The constructor is the startup check: the app refuses to start without a secret of at least
 * {@value #MIN_SECRET_LENGTH} characters. Messages name the setting, never the value.
 */
@Component
public class RoundTokens {

	/** A token is accepted for this long after it was issued (spec 3, {@code ROUND_TOKEN_MAX_AGE}). */
	public static final Duration MAX_AGE = Duration.ofHours(24);

	/** The shortest secret the startup check accepts, e.g. {@code openssl rand -base64 32} (44 characters). */
	public static final int MIN_SECRET_LENGTH = 32;

	/** A token issued "in the future" by more than this (another server clock) is refused. */
	private static final Duration CLOCK_SKEW = Duration.ofMinutes(1);

	private static final byte VERSION = 1;

	/** Version, round id, 5 entry ids, issue time. */
	private static final int PAYLOAD_LENGTH = 1 + 16 + RankingMath.ROUND_SIZE * 16 + 8;

	/** Keeps a signature of this token apart from any other HMAC the secret might ever be used for. */
	private static final byte[] DOMAIN = "pmdb ranking round\n".getBytes(StandardCharsets.UTF_8);

	private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

	private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

	private final SecretKeySpec key;

	public RoundTokens(RankingProperties props) {
		validate(props.tokenSecret());
		this.key = new SecretKeySpec(props.tokenSecret().trim().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	/** The startup check of {@code APP_RANKING_TOKEN_SECRET}; the messages never contain the value. */
	public static void validate(String secret) {
		if (secret == null || secret.isBlank()) {
			throw new IllegalStateException(
					"APP_RANKING_TOKEN_SECRET is missing. Create one with: openssl rand -base64 32");
		}
		if (secret.trim().length() < MIN_SECRET_LENGTH) {
			throw new IllegalStateException("APP_RANKING_TOKEN_SECRET is too short (at least " + MIN_SECRET_LENGTH
					+ " characters). Create one with: openssl rand -base64 32");
		}
	}

	/** A picked round as the token carries it: its id and its 5 entries in display order. */
	public record Round(UUID roundId, List<UUID> entryIds) {

		public Round {
			if (entryIds.size() != RankingMath.ROUND_SIZE) {
				throw new IllegalArgumentException("a round has " + RankingMath.ROUND_SIZE + " entries");
			}
			entryIds = List.copyOf(entryIds);
		}

	}

	/** The token of {@code round}, issued at {@code issuedAt} to the session with this (raw) session token. */
	public String issue(Round round, Instant issuedAt, String sessionToken) {
		ByteBuffer payload = ByteBuffer.allocate(PAYLOAD_LENGTH);
		payload.put(VERSION);
		put(payload, round.roundId());
		round.entryIds().forEach(id -> put(payload, id));
		payload.putLong(issuedAt.getEpochSecond());
		byte[] bytes = payload.array();
		return ENCODER.encodeToString(bytes) + "." + ENCODER.encodeToString(sign(bytes, sessionToken));
	}

	/**
	 * The round of {@code token} if it is one this server issued to this session, not older than {@link #MAX_AGE} at
	 * {@code now}; otherwise empty (garbage, another session, a changed byte, expired: all the same).
	 */
	public Optional<Round> verify(String token, String sessionToken, Instant now) {
		if (token == null || sessionToken == null || token.length() > 512) {
			return Optional.empty();
		}
		int dot = token.indexOf('.');
		if (dot < 0 || token.indexOf('.', dot + 1) >= 0) {
			return Optional.empty();
		}
		byte[] payload;
		byte[] signature;
		try {
			payload = DECODER.decode(token.substring(0, dot));
			signature = DECODER.decode(token.substring(dot + 1));
		}
		catch (IllegalArgumentException e) {
			return Optional.empty();
		}
		// only the one spelling issue() writes (the decoder ignores unused bits of the last character)
		if (!token.equals(ENCODER.encodeToString(payload) + "." + ENCODER.encodeToString(signature))) {
			return Optional.empty();
		}
		if (payload.length != PAYLOAD_LENGTH || !MessageDigest.isEqual(signature, sign(payload, sessionToken))) {
			return Optional.empty();
		}
		ByteBuffer buffer = ByteBuffer.wrap(payload);
		if (buffer.get() != VERSION) {
			return Optional.empty();
		}
		UUID roundId = uuid(buffer);
		List<UUID> entryIds = new ArrayList<>();
		for (int i = 0; i < RankingMath.ROUND_SIZE; i++) {
			entryIds.add(uuid(buffer));
		}
		Instant issuedAt = Instant.ofEpochSecond(buffer.getLong());
		if (issuedAt.isAfter(now.plus(CLOCK_SKEW)) || issuedAt.plus(MAX_AGE).isBefore(now)) {
			return Optional.empty();
		}
		return Optional.of(new Round(roundId, entryIds));
	}

	private byte[] sign(byte[] payload, String sessionToken) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(key);
			mac.update(DOMAIN);
			mac.update(payload);
			mac.update(SessionTokens.hash(sessionToken).getBytes(StandardCharsets.UTF_8));
			return mac.doFinal();
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("HmacSHA256 is not available", e);
		}
	}

	private static void put(ByteBuffer buffer, UUID id) {
		buffer.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
	}

	private static UUID uuid(ByteBuffer buffer) {
		return new UUID(buffer.getLong(), buffer.getLong());
	}

}
