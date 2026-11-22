package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.exception.FieldValidationException;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.api.Test;

/**
 * The trailer rule (step 16, plan.md → Feature 7 "The field"): a YouTube link or a bare key becomes the key, anything
 * else is rejected.
 */
class TrailerLinksTest {

	/**
	 * The cases the frontend repeats for the form's check: {@code frontend/src/app/utils/trailer-link.spec.ts}
	 * ({@code SHARED_CASES}); change both together. Each is {input, the key or null}.
	 */
	static final List<String[]> SHARED_CASES = List.of(
			// accepted: a bare key, and the usual link forms
			new String[] { "dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "  dQw4w9WgXcQ\t", "dQw4w9WgXcQ" },
			new String[] { "a-b_c-d_e-f", "a-b_c-d_e-f" },
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "http://youtube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "www.youtube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "youtube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "HTTPS://WWW.YouTube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "https://m.youtube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "https://music.youtube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube.com/watch?feature=share&v=dQw4w9WgXcQ&t=42s", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123&index=2", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube.com/watch/?v=dQw4w9WgXcQ#comments", "dQw4w9WgXcQ" },
			new String[] { "https://youtu.be/dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "youtu.be/dQw4w9WgXcQ?si=abc&t=10", "dQw4w9WgXcQ" },
			new String[] { "https://youtu.be/dQw4w9WgXcQ/", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube.com/embed/dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube.com/shorts/dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube.com/live/dQw4w9WgXcQ?feature=share", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "youtube-nocookie.com/embed/dQw4w9WgXcQ/", "dQw4w9WgXcQ" },
			// rejected
			new String[] { "", null },
			new String[] { "   ", null },
			new String[] { "dQw4w9WgXc", null },
			new String[] { "dQw4w9WgXcQQ", null },
			new String[] { "dQw4w9WgXc!", null },
			new String[] { "dQw4w 9WgXcQ", null },
			new String[] { "https://vimeo.com/123456789", null },
			new String[] { "https://youtube.com.example.org/watch?v=dQw4w9WgXcQ", null },
			new String[] { "https://notyoutube.com/watch?v=dQw4w9WgXcQ", null },
			new String[] { "https://www.youtube.com.evil/watch?v=dQw4w9WgXcQ", null },
			new String[] { "https://user@www.youtube.com/watch?v=dQw4w9WgXcQ", null },
			new String[] { "https://www.youtube.com:8443/watch?v=dQw4w9WgXcQ", null },
			new String[] { "ftp://www.youtube.com/watch?v=dQw4w9WgXcQ", null },
			new String[] { "javascript:alert(1)//youtube.com/watch?v=dQw4w9WgXcQ", null },
			new String[] { "data:text/html,dQw4w9WgXcQ", null },
			new String[] { "//www.youtube.com/watch?v=dQw4w9WgXcQ", null },
			new String[] { "https://www.youtube.com/watch", null },
			new String[] { "https://www.youtube.com/watch?vv=dQw4w9WgXcQ", null },
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXc", null },
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXcQx", null },
			new String[] { "https://www.youtube.com/watch?list=PL123&v=", null },
			new String[] { "https://www.youtube.com/playlist?list=PL123", null },
			new String[] { "https://www.youtube.com/@somechannel", null },
			new String[] { "https://www.youtube.com/dQw4w9WgXcQ", null },
			new String[] { "https://youtu.be/", null },
			new String[] { "https://youtu.be/watch?v=dQw4w9WgXcQ", null },
			new String[] { "https://www.youtube-nocookie.com/watch?v=dQw4w9WgXcQ", null },
			new String[] { "https://www.youtube.com/Watch?v=dQw4w9WgXcQ", null },
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXcQ extra", null },
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXcQé", null },
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXcQ&x=" + "a".repeat(2000), null });

	@ParameterizedTest(name = "{0} -> {1}")
	@FieldSource("SHARED_CASES")
	void sharedCases(String input, String key) {
		assertThat(TrailerLinks.key(input)).isEqualTo(key);
	}

	@Test
	void nullIsNoKey() {
		assertThat(TrailerLinks.key(null)).isNull();
	}

	@Test
	void checkAnswersTheKeyOrA400UnderTheGivenField() {
		assertThat(TrailerLinks.check("https://youtu.be/dQw4w9WgXcQ", "entries[0].trailer")).isEqualTo("dQw4w9WgXcQ");
		assertThatThrownBy(() -> TrailerLinks.check("https://vimeo.com/1", "entries[3].trailer"))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsExactly(java.util.Map.entry("entries[3].trailer", TrailerLinks.MESSAGE)));
	}

}
