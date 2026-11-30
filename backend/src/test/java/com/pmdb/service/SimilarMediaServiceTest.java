package com.pmdb.service;

import static com.pmdb.service.Inputs.movie;
import static com.pmdb.service.Inputs.series;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.exception.NotFoundException;
import com.pmdb.exception.TmdbUnavailableException;
import com.pmdb.model.SessionContext;
import com.pmdb.model.SimilarMedia;
import com.pmdb.model.enums.EntryType;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Similar tab's rules (step 33, plan.md → Feature 24) against a real database and the WireMock TMDB (the derived
 * recommendation pages of movie 949 and tv 1396, see TmdbWireMockConfiguration): TMDB's order, the entry's own id left
 * out, at most 20, the library match of the same type the session sees (the first by title), and what answers nothing.
 * Every test rolls back.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@Transactional
class SimilarMediaServiceTest {

	static final SessionContext NORMAL = SessionContext.NORMAL;

	static final SessionContext FULL = SessionContext.FULL;

	/** Movie 949's recommendations in normal mode: the adult 990100 dropped, 949 itself left out, the first 20. */
	static final List<Integer> HEAT_NORMAL = List.of(136795, 4242, 14412, 9604, 1108566, 40095, 16969, 15794, 1015963,
			42023, 593180, 18406, 621682, 10633, 327703, 14580, 4579, 353701, 39775, 174645);

	@Autowired
	EntryService entries;

	@Autowired
	TrashService trash;

	@Autowired
	TmdbService tmdb;

	private UUID create(SessionContext ctx, Inputs input) {
		return entries.create(ctx, input.build()).entry().getId();
	}

	private UUID heat() {
		return create(NORMAL, movie("Heat").set("tmdbId", 949));
	}

	@Test
	void theRecommendationsComeInTmdbsOrderWithoutTheEntryItselfAtMost20() {
		List<SimilarMedia> list = tmdb.similarMedia(NORMAL, heat());
		assertThat(list).extracting(SimilarMedia::tmdbId).containsExactlyElementsOf(HEAT_NORMAL);
		SimilarMedia first = list.getFirst();
		assertThat(first.type()).isEqualTo(EntryType.MOVIE);
		assertThat(first.title()).isEqualTo("The Heat");
		assertThat(first.releaseDate()).isEqualTo(LocalDate.of(2013, 6, 27));
		assertThat(first.posterPath()).startsWith("/");
		assertThat(first.entryId()).isNull();
		assertThat(list.get(1).title()).isEqualTo("Fake Recommendation Test Movie");
		assertThat(list.get(1).posterPath()).isNull();
	}

	@Test
	void fullModeKeepsTheAdultTitlesTmdbRecommends() {
		List<SimilarMedia> list = tmdb.similarMedia(FULL, heat());
		assertThat(list).hasSize(20);
		assertThat(list).extracting(SimilarMedia::tmdbId).startsWith(990100, 136795, 4242).doesNotContain(949, 174645);
	}

	@Test
	void aSeriesGetsTheTvRecommendations() {
		UUID bb = create(NORMAL, series("Breaking Bad").set("tmdbId", 1396));
		assertThat(tmdb.similarMedia(NORMAL, bb)).extracting(SimilarMedia::tmdbId)
			.containsExactly(100088, 337563, 232533, 326283, 302540, 62141);
		assertThat(tmdb.similarMedia(NORMAL, bb)).allSatisfy(m -> assertThat(m.type()).isEqualTo(EntryType.SERIES));
		assertThat(tmdb.similarMedia(FULL, bb)).extracting(SimilarMedia::tmdbId).startsWith(100088, 990110);
	}

	@Test
	void aRecommendationInTheLibraryCarriesItsEntryOfTheSameTypeTheFirstByTitle() {
		UUID heat = heat();
		UUID theHeat = create(NORMAL, movie("The Heat").set("tmdbId", 136795));
		UUID b = create(NORMAL, movie("B Body Heat").set("tmdbId", 14412));
		UUID a = create(NORMAL, movie("A Body Heat").set("tmdbId", 14412));
		// a series with a movie's TMDB id is another title; a trashed movie is not in the library
		create(NORMAL, series("Red Heat, the show").set("tmdbId", 9604));
		UUID trashed = create(NORMAL, movie("Dead Heat").set("tmdbId", 40095));
		trash.moveToTrash(NORMAL, trashed);

		List<SimilarMedia> list = tmdb.similarMedia(NORMAL, heat);
		assertThat(byTmdbId(list, 136795).entryId()).isEqualTo(theHeat);
		assertThat(byTmdbId(list, 14412).entryId()).isEqualTo(a).isNotEqualTo(b);
		assertThat(byTmdbId(list, 9604).entryId()).isNull();
		assertThat(byTmdbId(list, 40095).entryId()).isNull();
		assertThat(list).filteredOn(m -> m.entryId() != null).hasSize(2);
	}

	@Test
	void aHiddenEntryIsAMatchOnlyInFullMode() {
		UUID heat = heat();
		UUID hidden = create(FULL, movie("Hidden copy").set("tmdbId", 4242).hidden(true));
		assertThat(byTmdbId(tmdb.similarMedia(NORMAL, heat), 4242).entryId()).isNull();
		assertThat(byTmdbId(tmdb.similarMedia(FULL, heat), 4242).entryId()).isEqualTo(hidden);
	}

	@Test
	void aHiddenTrashedOrUnknownEntryIsNotFound() {
		UUID hidden = create(FULL, movie("Hidden Heat").set("tmdbId", 949).hidden(true));
		assertThatThrownBy(() -> tmdb.similarMedia(NORMAL, hidden)).isInstanceOf(NotFoundException.class);
		assertThat(tmdb.similarMedia(FULL, hidden)).hasSize(20);
		UUID trashed = heat();
		trash.moveToTrash(NORMAL, trashed);
		assertThatThrownBy(() -> tmdb.similarMedia(NORMAL, trashed)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> tmdb.similarMedia(FULL, UUID.randomUUID())).isInstanceOf(NotFoundException.class);
	}

	@Test
	void anEntryWithoutATmdbIdOrWithOneTmdbDoesNotKnowHasNone() {
		assertThat(tmdb.similarMedia(NORMAL, create(NORMAL, movie("By hand")))).isEmpty();
		assertThat(tmdb.similarMedia(NORMAL, create(NORMAL, movie("Unknown to TMDB").set("tmdbId", 123456)))).isEmpty();
	}

	@Test
	void aTmdbOutageIsUnavailable() {
		UUID broken = create(NORMAL, movie("Broken").set("tmdbId", 999500));
		assertThatThrownBy(() -> tmdb.similarMedia(NORMAL, broken)).isInstanceOf(TmdbUnavailableException.class);
	}

	private static SimilarMedia byTmdbId(List<SimilarMedia> list, int tmdbId) {
		return list.stream().filter(m -> m.tmdbId() == tmdbId).findFirst().orElseThrow();
	}

}
