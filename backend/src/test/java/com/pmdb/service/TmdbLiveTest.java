package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TmdbLive;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.enums.EntryType;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.web.client.RestClient;

/**
 * Opt-in checks against the <b>real</b> TMDB, through {@link TmdbClient} and {@link TmdbMapper}: they only run with
 * {@code TMDB_LIVE_TEST=true} (the token comes from {@code TMDB_API_KEY} or {@code backend/.env}, see {@link TmdbLive}):
 *
 * <pre>
 * TMDB_LIVE_TEST=true ./mvnw test -Dtest=TmdbLiveTest
 * </pre>
 *
 * They check the structure TMDB sends (what the mapper relies on), not exact values, which change over time. When they
 * fail, TMDB changed something: fix the mapper, then re-record the fixtures ({@code TmdbFixtureRecorder}).
 */
@EnabledIfEnvironmentVariable(named = TmdbLive.FLAG, matches = "true")
class TmdbLiveTest {

	static TmdbClient client;

	final TmdbMapper mapper = new TmdbMapper(TestTmdb.RELEASED);

	@BeforeAll
	static void connect() {
		client = new TmdbClient(TmdbLive.properties(), RestClient.builder(), TestTmdb.RELEASED, TestTmdb.JSON);
	}

	@Test
	void searchFindsMoviesAndSeries() {
		List<TmdbSearchHit> movies = mapper.searchHits(EntryType.MOVIE, client.search(false, EntryType.MOVIE, "Heat"));
		assertThat(movies).isNotEmpty().allSatisfy(h -> {
			assertThat(h.tmdbId()).isPositive();
			assertThat(h.type()).isEqualTo(EntryType.MOVIE);
			assertThat(h.title()).isNotBlank();
		});
		assertThat(movies).anySatisfy(h -> assertThat(h.tmdbId()).isEqualTo(949));
		assertThat(movies).anySatisfy(h -> assertThat(h.releaseDate()).isNotNull());

		List<TmdbSearchHit> shows = mapper.searchHits(EntryType.SERIES,
				client.search(false, EntryType.SERIES, "Breaking Bad"));
		assertThat(shows).anySatisfy(h -> {
			assertThat(h.tmdbId()).isEqualTo(1396);
			assertThat(h.type()).isEqualTo(EntryType.SERIES);
			assertThat(h.title()).isNotBlank();
			assertThat(h.releaseDate()).isNotNull();
		});
	}

	@Test
	void aMovieHasEveryFieldTheMapperReads() {
		TmdbValues heat = mapper.movie(client.movie(false,949));
		assertThat(heat.type()).isEqualTo(EntryType.MOVIE);
		assertThat(heat.tmdbId()).isEqualTo(949);
		assertThat(heat.title()).isNotBlank();
		assertThat(heat.originalTitle()).isNotBlank();
		assertThat(heat.releaseDate()).isNotNull();
		assertThat(heat.description()).isNotBlank();
		assertThat(heat.posterPath()).startsWith("/");
		assertThat(heat.runtimeMinutes()).isPositive();
		assertThat(heat.genres()).isNotEmpty().allSatisfy(g -> {
			assertThat(g.tmdbGenreId()).isPositive();
			assertThat(g.name()).isNotBlank();
		});
		assertThat(heat.seasons()).isNull();
		assertThat(heat.seriesStatus()).isNull();
		// step 13: the cast comes with the details request, each actor with its roles
		assertThat(heat.cast()).hasSizeGreaterThan(20).first().satisfies(m -> {
			assertThat(m.name()).isNotBlank();
			assertThat(m.order()).isZero();
			assertThat(m.roles()).isNotEmpty().allSatisfy(r -> assertThat(r.character()).isNotBlank());
		});
		// step 16: the videos come with the same request, and Heat has a YouTube trailer
		assertThat(client.movie(false, 949).videos().results()).isNotEmpty()
			.allSatisfy(v -> assertThat(v.language()).isIn("en", null));
		assertThat(heat.trailer()).matches("[A-Za-z0-9_-]{11}");
		// step 34: the keywords come with the same request, a movie's as keywords.keywords
		assertThat(client.movie(false, 949).keywords().keywords()).isNotEmpty();
		assertThat(heat.keywords()).isNotEmpty().allSatisfy(k -> assertThat(k.name()).isNotBlank());
	}

	@Test
	void aSeriesHasSeasonsAndAnAiringStatus() {
		TmdbValues bb = mapper.series(client.series(false,1396));
		assertThat(bb.type()).isEqualTo(EntryType.SERIES);
		assertThat(bb.title()).isNotBlank();
		assertThat(bb.releaseDate()).isNotNull();
		assertThat(bb.posterPath()).startsWith("/");
		assertThat(bb.seriesStatus()).as("a known airing status").isNotNull();
		assertThat(bb.genres()).isNotEmpty();
		assertThat(bb.runtimeMinutes()).isNull();
		assertThat(bb.seasons()).hasSizeGreaterThan(1).allSatisfy(s -> {
			assertThat(s.seasonNumber()).isPositive();
			assertThat(s.episodeCount()).isPositive();
		});
		assertThat(bb.seasons()).extracting(SeasonInfo::seasonNumber).isSorted().doesNotHaveDuplicates();
		// step 13: the cast of all seasons, with episode counts
		assertThat(bb.cast()).isNotEmpty().first().satisfies(m -> assertThat(m.roles()).allSatisfy(
				r -> assertThat(r.episodeCount()).isPositive()));
		assertThat(client.series(false, 1396).videos()).as("step 16: the videos of a series").isNotNull();
		// step 34: a series' keywords are keywords.results
		assertThat(client.series(false, 1396).keywords().results()).isNotEmpty();
		assertThat(bb.keywords()).isNotEmpty();
	}

	/**
	 * Step 10 relies on TMDB sending {@code adult} / {@code softcore} (the full-mode pre-tick of the hide toggle), and
	 * {@code TmdbMapper.flagged} treats a missing flag as false, so a TMDB that drops or renames them would break the
	 * pre-tick silently while the static edge fixtures stay green (review R33). Search results only carry
	 * {@code adult}; the movie and tv details carry both.
	 */
	@Test
	void tmdbStillSendsTheAdultAndSoftcoreFlags() {
		String why = "TMDB no longer sends this flag: the step 10 full-mode pre-tick of the hide toggle depends on it";
		assertThat(client.movie(false, 949).adult()).as("movie 949 adult. " + why).isEqualTo(Boolean.FALSE);
		assertThat(client.movie(false, 949).softcore()).as("movie 949 softcore. " + why).isEqualTo(Boolean.FALSE);
		assertThat(client.series(false, 1396).adult()).as("tv 1396 adult. " + why).isEqualTo(Boolean.FALSE);
		assertThat(client.series(false, 1396).softcore()).as("tv 1396 softcore. " + why).isEqualTo(Boolean.FALSE);
		assertThat(client.search(false, EntryType.MOVIE, "Heat").results().get(0).adult())
			.as("first search/movie result adult. " + why)
			.isEqualTo(Boolean.FALSE);
	}

	@Test
	void anIdTmdbDoesNotKnowIsNotFound() {
		assertThatThrownBy(() -> client.movie(false,999999999)).isInstanceOf(NotFoundException.class);
	}

}
