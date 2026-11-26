package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.exception.FieldValidationException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The picture URL rule (plan.md → Feature 5 "Pictures by URL"); the same cases as {@code utils/picture-url.spec.ts} (keep both lists identical). */
class PictureUrlsTest {

	@Test
	void httpAndHttpsUrlsWithAHostAreAccepted() {
		for (String ok : List.of("https://image.tmdb.org/t/p/w185/abc.jpg", "http://example.org/a.png",
				"HTTPS://Example.org/a.jpg", "https://example.org:8443/a.jpg?size=2#top", "https://example.org",
				"https://example.org/" + "a".repeat(1980), "https://m.media-amazon.com/images/M/MV5B@._V1_.jpg")) {
			assertThat(PictureUrls.valid(ok)).as(ok.length() > 100 ? "2000 characters" : ok).isTrue();
		}
		assertThat(PictureUrls.check("  https://example.org/a.jpg\t", "pictureUrl")).isEqualTo("https://example.org/a.jpg");
	}

	@Test
	void everythingElseIsRefused() {
		for (String bad : Arrays.asList(null, "", "   ", "javascript:alert(1)", "data:image/png;base64,AAAA",
				"ftp://example.org/a.jpg", "file:///etc/passwd", "//example.org/a.jpg", "/a.jpg", "example.org/a.jpg",
				"https://", "https:///a.jpg", "https://user:pw@example.org/a.jpg", "https://user@example.org/a.jpg",
				"https://example.org/a b.jpg", "https://example.org/a\u0000.jpg", "https://example.org/a\n.jpg",
				"https://example.org/a .jpg", "https:example.org", "https://example.org/" + "a".repeat(1981), "https://e.com/a|b.jpg",
				"https://e.com/img[1].jpg", "https://e.com/a%zz.jpg", "https://e.com/a\"b.jpg", "https://e.com/a{b}.jpg")) {
			assertThat(PictureUrls.valid(bad)).as(bad == null ? "null" : bad.length() > 100 ? "2001 characters" : bad)
				.isFalse();
		}
		assertThatThrownBy(() -> PictureUrls.check("javascript:alert(1)", "people[2].pictureUrl"))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsEntry("people[2].pictureUrl", PictureUrls.MESSAGE));
	}

	@Test
	void tmdbProfileUrlIsTheW185PhotoOfAWellFormedPath() {
		org.assertj.core.api.Assertions.assertThat(PictureUrls.tmdbProfileUrl("/abc.jpg"))
			.isEqualTo("https://image.tmdb.org/t/p/w185/abc.jpg");
		org.assertj.core.api.Assertions.assertThat(PictureUrls.valid(PictureUrls.tmdbProfileUrl("/abc.jpg"))).isTrue();
		for (String bad : new String[] { null, "", "abc.jpg", "/a b", "/" + "x".repeat(200) }) {
			org.assertj.core.api.Assertions.assertThat(PictureUrls.tmdbProfileUrl(bad)).as(String.valueOf(bad)).isNull();
		}
	}

}
