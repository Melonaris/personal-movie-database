package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;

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
			new String[] { "\ndQw4w9WgXcQ\r\n", "dQw4w9WgXcQ" },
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
			// accepted: Dailymotion links in every form, and the stored form (step 29, plan.md Feature 21)
			new String[] { "https://www.dailymotion.com/video/x8abc12", "dailymotion:x8abc12" },
			new String[] { "http://dailymotion.com/video/x8abc12", "dailymotion:x8abc12" },
			new String[] { "www.dailymotion.com/video/x8abc12", "dailymotion:x8abc12" },
			new String[] { "dailymotion.com/video/x8abc12", "dailymotion:x8abc12" },
			new String[] { "HTTPS://WWW.Dailymotion.COM/video/x8abc12", "dailymotion:x8abc12" },
			new String[] { "https://m.dailymotion.com/video/x8abc12", "dailymotion:x8abc12" },
			new String[] { "https://www.dailymotion.com/video/x8abc12/", "dailymotion:x8abc12" },
			new String[] { "https://www.dailymotion.com/video/x8abc12?playlist=x6hynp&start=30", "dailymotion:x8abc12" },
			new String[] { "https://www.dailymotion.com/video/x8abc12#t=30", "dailymotion:x8abc12" },
			new String[] { "https://www.dailymotion.com/video/x7tgad0_some-title_news", "dailymotion:x7tgad0" },
			new String[] { "https://www.dailymotion.com/video/x7tgad0_some-title_news/?a=b", "dailymotion:x7tgad0" },
			new String[] { "https://www.dailymotion.com/embed/video/x8abc12", "dailymotion:x8abc12" },
			new String[] { "dailymotion.com/embed/video/x8abc12/?autoplay=1", "dailymotion:x8abc12" },
			new String[] { "https://www.dailymotion.com/video/k1AbC9", "dailymotion:k1AbC9" },
			new String[] { "https://www.dailymotion.com/video/x8Ab", "dailymotion:x8Ab" },
			new String[] { "https://www.dailymotion.com/video/xAbCdEfGhIjKlMnOpQrS", "dailymotion:xAbCdEfGhIjKlMnOpQrS" },
			new String[] { "https://dai.ly/x8abc12", "dailymotion:x8abc12" },
			new String[] { "dai.ly/x8abc12/", "dailymotion:x8abc12" },
			new String[] { "http://DAI.LY/k8abc12?start=5", "dailymotion:k8abc12" },
			new String[] { "https://geo.dailymotion.com/player.html?video=x8abc12", "dailymotion:x8abc12" },
			new String[] { "geo.dailymotion.com/player.html?mute=1&video=x8abc12&start=30", "dailymotion:x8abc12" },
			new String[] { "https://geo.dailymotion.com/player/xyz12.html?video=x8abc12", "dailymotion:x8abc12" },
			new String[] { "https://geo.dailymotion.com/player/xyz12.html?video=x8abc12&queue-enable=false#top",
					"dailymotion:x8abc12" },
			new String[] { "dailymotion:x8abc12", "dailymotion:x8abc12" },
			new String[] { "  dailymotion:k8abc12\t", "dailymotion:k8abc12" },
			// rejected
			new String[] { "", null },
			new String[] { "   ", null },
			new String[] { "dQw4w9WgXc", null },
			new String[] { "dQw4w9WgXcQQ", null },
			new String[] { "dQw4w9WgXc!", null },
			new String[] { "dQw4w 9WgXcQ", null },
			// only characters up to U+0020 are trimmed, on both sides (review of step 16)
			new String[] { "dQw4w9WgXcQ\u00a0", null },
			new String[] { "\u2003dQw4w9WgXcQ", null },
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
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXcQ\u00e9", null },
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXcQ&x=" + "a".repeat(2000), null },
			// rejected: Dailymotion inputs (step 29)
			new String[] { "https://www.dailymotion.com/playlist/x6hynp", null },
			new String[] { "https://www.dailymotion.com/user/name", null },
			new String[] { "https://www.dailymotion.com/", null },
			new String[] { "dailymotion.com", null },
			new String[] { "https://www.dailymotion.com/video/", null },
			new String[] { "https://www.dailymotion.com/video/a8abc12", null },
			new String[] { "https://www.dailymotion.com/video/x8ab-c12", null },
			new String[] { "https://www.dailymotion.com/video/x8a", null },
			new String[] { "https://www.dailymotion.com/video/xAbCdEfGhIjKlMnOpQrSt", null },
			new String[] { "https://www.dailymotion.com/embed/x8abc12", null },
			new String[] { "https://www.dailymotion.com/video/x8abc12/extra", null },
			new String[] { "https://dai.ly/", null },
			new String[] { "https://dai.ly/a8abc12", null },
			new String[] { "https://dai.ly/video/x8abc12", null },
			new String[] { "https://geo.dailymotion.com/player.html", null },
			new String[] { "https://geo.dailymotion.com/player.html?playlist=x6hynp", null },
			new String[] { "https://geo.dailymotion.com/player.html?video=a8abc12", null },
			new String[] { "https://geo.dailymotion.com/player.html?video=x8abc12x8abc12x8abc12", null },
			new String[] { "https://geo.dailymotion.com/player.html?video=a8abc12&video=x8abc12", null },
			new String[] { "https://geo.dailymotion.com/player/xy-z.html?video=x8abc12", null },
			new String[] { "https://geo.dailymotion.com/video/x8abc12", null },
			new String[] { "x8abc12", null },
			new String[] { "Dailymotion:x8abc12", null },
			new String[] { "dailymotion:", null },
			new String[] { "dailymotion:a8abc12", null },
			new String[] { "dailymotion:x8abc12/", null },
			new String[] { "dailymotion:x8ab-c12", null },
			new String[] { "vimeo:123456", null },
			new String[] { "https://dailymotion.com.example.org/video/x8abc12", null },
			new String[] { "https://notdailymotion.com/video/x8abc12", null },
			new String[] { "https://dailymotion.com:443/video/x8abc12", null },
			new String[] { "https://user@dailymotion.com/video/x8abc12", null },
			new String[] { "ftp://www.dailymotion.com/video/x8abc12", null },
			new String[] { "javascript:alert(1)//dailymotion.com/video/x8abc12", null },
			new String[] { "data:text/html,dailymotion.com/video/x8abc12", null },
			new String[] { "https://www.dailymotion.com/video/x8abc12 extra", null },
			new String[] { "https://www.dailymotion.com/video/x8abc12é", null });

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
	void isYouTubeKeyIsYouTubeOnlyAndIsKeyTakesBothStoredForms() {
		assertThat(TrailerLinks.isYouTubeKey("dQw4w9WgXcQ")).isTrue();
		assertThat(TrailerLinks.isYouTubeKey("dailymotion:x8abc12")).isFalse();
		assertThat(TrailerLinks.isYouTubeKey("x8abc12")).isFalse();
		assertThat(TrailerLinks.isYouTubeKey(null)).isFalse();
		assertThat(TrailerLinks.isKey("dQw4w9WgXcQ")).isTrue();
		assertThat(TrailerLinks.isKey("dailymotion:x8abc12")).isTrue();
		assertThat(TrailerLinks.isKey("dailymotion:k8abc12")).isTrue();
		assertThat(TrailerLinks.isKey("dailymotion:a8abc12")).isFalse();
		assertThat(TrailerLinks.isKey("Dailymotion:x8abc12")).isFalse();
		assertThat(TrailerLinks.isKey("https://www.dailymotion.com/video/x8abc12")).isFalse();
		assertThat(TrailerLinks.isKey(" dailymotion:x8abc12")).isFalse();
		assertThat(TrailerLinks.isKey(null)).isFalse();
	}

}
