package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

/**
 * The shorts rule (step 30, plan.md → Feature 22 "Links"): a YouTube link or key becomes the key, anything else
 * (Instagram too, since step 30.10) is rejected.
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
			new String[] { "DHYnmSYppVC1", null },
			new String[] { "https://www.youtube.com/watch?v=dQw4w9WgXcQ&x=" + "a".repeat(2000), null },
			// rejected: Instagram (removed in step 30.10; its links and the old stored form are ordinary invalid links)
			new String[] { "https://www.instagram.com/reel/DHYnmSYppVC", null },
			new String[] { "https://www.instagram.com/reel/DAZrdwpMEiv/?igsh=MWQ1ZGUxMzBkMA==", null },
			new String[] { "instagram.com/reels/DAZrdwpMEiv", null },
			new String[] { "www.instagram.com/p/C1a2B3c4D5e/", null },
			new String[] { "https://www.instagram.com/tv/B_a-1zZ", null },
			new String[] { "instagram:DHYnmSYppVC", null });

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
	void onlyTheOldStoredInstagramFormIsARemovedReel() {
		assertThat(ShortLinks.isRemovedInstagramKey("instagram:DHYnmSYppVC")).isTrue();
		assertThat(ShortLinks.isRemovedInstagramKey(" instagram:DHYnmSYppVC\n")).isTrue();
		assertThat(ShortLinks.isRemovedInstagramKey("instagram:" + "a".repeat(64))).isTrue();
		assertThat(ShortLinks.isRemovedInstagramKey("instagram:abcd")).isFalse();
		assertThat(ShortLinks.isRemovedInstagramKey("instagram:" + "a".repeat(65))).isFalse();
		assertThat(ShortLinks.isRemovedInstagramKey("Instagram:DHYnmSYppVC")).isFalse();
		assertThat(ShortLinks.isRemovedInstagramKey("instagram:DHYnm.SYppVC")).isFalse();
		assertThat(ShortLinks.isRemovedInstagramKey("https://www.instagram.com/reel/DHYnmSYppVC")).isFalse();
		assertThat(ShortLinks.isRemovedInstagramKey("xizCjjwdhIw")).isFalse();
		assertThat(ShortLinks.isRemovedInstagramKey(null)).isFalse();
	}

}
