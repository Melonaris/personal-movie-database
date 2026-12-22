package com.pmdb.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.model.EpisodeMessage.Episode;
import org.junit.jupiter.api.Test;

/** Step 35: the titles of the messages about new episodes. */
class EpisodeMessageTitleTest {

	@Test
	void oneSeveralAndAcrossSeasons() {
		assertThat(EpisodeMessage.title("Yellowjackets", new Episode(4, 5), new Episode(4, 5)))
			.isEqualTo("Yellowjackets: S4 E5 is out");
		assertThat(EpisodeMessage.title("Emily in Paris", new Episode(6, 1), new Episode(6, 10)))
			.isEqualTo("Emily in Paris: S6 E1–E10 are out");
		assertThat(EpisodeMessage.title("X", new Episode(1, 10), new Episode(2, 3)))
			.isEqualTo("X: S1 E10 – S2 E3 are out");
	}

	@Test
	void aLongSeriesTitleIsCutTheEpisodesNever() {
		String fits = "x".repeat(200 - ": S4 E5 is out".length());
		assertThat(EpisodeMessage.title(fits, new Episode(4, 5), new Episode(4, 5))).hasSize(200).startsWith(fits + ":");
		assertThat(EpisodeMessage.title(fits + "y", new Episode(4, 5), new Episode(4, 5))).hasSize(200)
			.endsWith("x…: S4 E5 is out");
		String cut = EpisodeMessage.title("😀".repeat(150), new Episode(4, 5), new Episode(4, 5));
		assertThat(cut.length()).isLessThanOrEqualTo(200);
		assertThat(cut).endsWith("😀…: S4 E5 is out");
	}

}
