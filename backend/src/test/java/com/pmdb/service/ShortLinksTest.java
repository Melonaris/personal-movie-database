package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

/**
 * The shorts rule (step 30, plan.md → Feature 22 "Links"): a YouTube link or key becomes the key, an Instagram Reel
 * or post link becomes {@code instagram:<code>}, anything else is rejected.
 */
class ShortLinksTest {

	/**
	 * The cases the frontend repeats: {@code frontend/src/app/utils/short-link.spec.ts} ({@code SHARED_CASES}); change
	 * both together. Each is {input, the key or null}.
	 */
	static final List<String[]> SHARED_CASES = List.of(
			// accepted: YouTube, every form the trailer takes (plan.md Feature 7)
			new String[] { "https://www.youtube.com/shorts/xizCjjwdhIw", "xizCjjwdhIw" },
			new String[] { "https://youtube.com/shorts/auQMz7wBCM0?si=abc", "auQMz7wBCM0" },
			new String[] { "youtube.com/shorts/auQMz7wBCM0/", "auQMz7wBCM0" },
			new String[] { "https://m.youtube.com/shorts/auQMz7wBCM0", "auQMz7wBCM0" },
			new String[] { "  https://www.youtube.com/watch?v=dQw4w9WgXcQ\t", "dQw4w9WgXcQ" },
			new String[] { "https://youtu.be/dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube.com/embed/dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube.com/live/dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			new String[] { "dQw4w9WgXcQ", "dQw4w9WgXcQ" },
			// accepted: Instagram
			new String[] { "https://www.instagram.com/reel/DHYnmSYppVC", "instagram:DHYnmSYppVC" },
			new String[] { "https://www.instagram.com/reel/DHYnmSYppVC/", "instagram:DHYnmSYppVC" },
			new String[] { "https://www.instagram.com/reel/DAZrdwpMEiv/?igsh=MWQ1ZGUxMzBkMA==", "instagram:DAZrdwpMEiv" },
			new String[] { "http://instagram.com/reel/DAZrdwpMEiv#x", "instagram:DAZrdwpMEiv" },
			new String[] { "instagram.com/reels/DAZrdwpMEiv", "instagram:DAZrdwpMEiv" },
			new String[] { "www.instagram.com/p/C1a2B3c4D5e/", "instagram:C1a2B3c4D5e" },
			new String[] { "HTTPS://WWW.Instagram.COM/tv/B_a-1zZ", "instagram:B_a-1zZ" },
			new String[] { "https://www.instagram.com/some.user_1/reel/DHYnmSYppVC/", "instagram:DHYnmSYppVC" },
			new String[] { "https://www.instagram.com/someuser/p/C1a2B3c4D5e", "instagram:C1a2B3c4D5e" },
			new String[] { "https://www.instagram.com/reel/abcde", "instagram:abcde" },
			new String[] { "https://www.instagram.com/reel/" + "a".repeat(64), "instagram:" + "a".repeat(64) },
			new String[] { "instagram:DHYnmSYppVC", "instagram:DHYnmSYppVC" },
			new String[] { "\ninstagram:DHYnmSYppVC ", "instagram:DHYnmSYppVC" },
			// rejected
			new String[] { "", null },
			new String[] { "   ", null },
			new String[] { "https://www.dailymotion.com/video/x8abc12", null },
			new String[] { "https://dai.ly/x8abc12", null },
			new String[] { "dailymotion:x8abc12", null },
			new String[] { "https://vimeo.com/123456789", null },
			new String[] { "https://www.youtube.com/playlist?list=PL123", null },
			new String[] { "https://www.youtube.com/@somechannel", null },
			new String[] { "https://www.youtube.com/shorts/dQw4w9WgXc", null },
			new String[] { "https://www.instagram.com/share/reel/BAbcdEfgh", null },
			new String[] { "https://www.instagram.com/share/BAbcdEfgh/", null },
			new String[] { "https://www.instagram.com/someuser/", null },
			new String[] { "https://www.instagram.com/someuser", null },
			new String[] { "https://www.instagram.com/stories/someuser/3456789012345678901/", null },
			new String[] { "https://www.instagram.com/reels/audio/1234567890123456/", null },
			new String[] { "https://www.instagram.com/reels/audio/", null },
			new String[] { "https://www.instagram.com/reel/", null },
			new String[] { "https://www.instagram.com/reel/abcd", null },
			new String[] { "https://www.instagram.com/reel/" + "a".repeat(65), null },
			new String[] { "https://www.instagram.com/reel/DHYnm.SYppVC", null },
			new String[] { "https://www.instagram.com/reel/DHYnmSYppVC/extra", null },
			new String[] { "https://www.instagram.com/a/b/reel/DHYnmSYppVC", null },
			new String[] { "https://www.instagram.com/explore/tags/dogs/", null },
			new String[] { "https://m.instagram.com/reel/DHYnmSYppVC", null },
			new String[] { "https://instagr.am/p/DHYnmSYppVC", null },
			new String[] { "https://www.instagram.com.example.org/reel/DHYnmSYppVC", null },
			new String[] { "https://notinstagram.com/reel/DHYnmSYppVC", null },
			new String[] { "https://user@www.instagram.com/reel/DHYnmSYppVC", null },
			new String[] { "https://www.instagram.com:443/reel/DHYnmSYppVC", null },
			new String[] { "ftp://www.instagram.com/reel/DHYnmSYppVC", null },
			new String[] { "javascript:alert(1)//www.instagram.com/reel/DHYnmSYppVC", null },
			new String[] { "//www.instagram.com/reel/DHYnmSYppVC", null },
			new String[] { "https://www.instagram.com/reel/DHYnmSYppVC extra", null },
			new String[] { "https://www.instagram.com/reel/DHYnmSYppVCé", null },
			new String[] { "https://www.instagram.com/reel/DHYnmSYppVC ", null },
			new String[] { "Instagram:DHYnmSYppVC", null },
			new String[] { "instagram:", null },
			new String[] { "instagram:abcd", null },
			new String[] { "instagram:DHYnmSYppVC/", null },
			new String[] { "DHYnmSYppVC1", null },
			new String[] { "https://www.instagram.com/reel/DHYnmSYppVC?x=" + "a".repeat(2000), null });

	@ParameterizedTest(name = "{0} -> {1}")
	@FieldSource("SHARED_CASES")
	void sharedCases(String input, String key) {
		assertThat(ShortLinks.key(input)).isEqualTo(key);
	}

	@Test
	void nullIsNoKey() {
		assertThat(ShortLinks.key(null)).isNull();
	}

	@Test
	void isKeyTakesBothStoredFormsExactly() {
		assertThat(ShortLinks.isKey("xizCjjwdhIw")).isTrue();
		assertThat(ShortLinks.isKey("instagram:DHYnmSYppVC")).isTrue();
		assertThat(ShortLinks.isKey("dailymotion:x8abc12")).isFalse();
		assertThat(ShortLinks.isKey("Instagram:DHYnmSYppVC")).isFalse();
		assertThat(ShortLinks.isKey(" instagram:DHYnmSYppVC")).isFalse();
		assertThat(ShortLinks.isKey("https://www.instagram.com/reel/DHYnmSYppVC")).isFalse();
		assertThat(ShortLinks.isKey(null)).isFalse();
	}

}
