package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** TMDB responses (the WireMock fixtures) to field values. */
class TmdbMapperTest {

	static WireMockServer tmdb;

	static TmdbClient client;

	final TmdbMapper mapper = new TmdbMapper();

	@BeforeAll
	static void start() {
		tmdb = TmdbWireMockConfiguration.startServer();
		client = new TmdbClient(TmdbWireMockConfiguration.properties(tmdb, TmdbWireMockConfiguration.TEST_KEY),
				RestClient.builder());
	}

	@AfterAll
	static void stop() {
		tmdb.stop();
	}

	@Test
	void aMovieMapsToTheCommonFieldsPlusRuntime() {
		TmdbValues v = mapper.movie(client.movie(949));
		assertThat(v.type()).isEqualTo(EntryType.MOVIE);
		assertThat(v.tmdbId()).isEqualTo(949);
		assertThat(v.title()).isEqualTo("Heat");
		assertThat(v.originalTitle()).isEqualTo("Heat");
		assertThat(v.releaseDate()).isEqualTo(LocalDate.of(1995, 12, 15));
		assertThat(v.description()).startsWith("Obsessive master thief");
		assertThat(v.posterPath()).isEqualTo("/umSVjVdbVwtx5ryCA2QXL44Durm.jpg");
		assertThat(v.runtimeMinutes()).isEqualTo(170);
		assertThat(v.genres()).containsExactly(new GenreRef(28, "Action"), new GenreRef(80, "Crime"),
				new GenreRef(18, "Drama"), new GenreRef(53, "Thriller"));
		assertThat(v.seriesStatus()).isNull();
		assertThat(v.seasons()).isNull();
	}

	@Test
	void aSeriesMapsSeasonsWithoutSpecialsAndTheAiringStatus() {
		TmdbValues bb = mapper.series(client.series(1396));
		assertThat(bb.type()).isEqualTo(EntryType.SERIES);
		assertThat(bb.title()).isEqualTo("Breaking Bad");
		assertThat(bb.releaseDate()).isEqualTo(LocalDate.of(2008, 1, 20));
		assertThat(bb.seriesStatus()).isEqualTo(SeriesStatus.ENDED);
		assertThat(bb.runtimeMinutes()).isNull();
		assertThat(bb.seasons()).containsExactly(new SeasonInfo(1, 7), new SeasonInfo(2, 13), new SeasonInfo(3, 13),
				new SeasonInfo(4, 13), new SeasonInfo(5, 16));
		assertThat(bb.seasons().stream().mapToInt(SeasonInfo::episodeCount).sum()).isEqualTo(62);
		assertThat(bb.genreNames()).containsExactly("Drama", "Crime");

		TmdbValues tlou = mapper.series(client.series(100088));
		assertThat(tlou.seriesStatus()).isEqualTo(SeriesStatus.RETURNING);
		// season 3 is announced without episodes yet
		assertThat(tlou.seasons()).containsExactly(new SeasonInfo(1, 9), new SeasonInfo(2, 7));
	}

	@Test
	void whatTmdbDoesNotKnowIsNull() {
		TmdbValues v = mapper.movie(client.movie(550000));
		assertThat(v.title()).isEqualTo("Untitled Short");
		assertThat(v.releaseDate()).isNull();
		assertThat(v.description()).isNull();
		assertThat(v.posterPath()).isNull();
		assertThat(v.runtimeMinutes()).isNull();
		assertThat(v.genres()).isEmpty();
	}

	@Test
	void everyTmdbAiringStatusHasAnAnswer() {
		assertThat(TmdbMapper.seriesStatus("Returning Series")).isEqualTo(SeriesStatus.RETURNING);
		assertThat(TmdbMapper.seriesStatus("Ended")).isEqualTo(SeriesStatus.ENDED);
		assertThat(TmdbMapper.seriesStatus("Canceled")).isEqualTo(SeriesStatus.CANCELED);
		assertThat(TmdbMapper.seriesStatus("Cancelled")).isEqualTo(SeriesStatus.CANCELED);
		assertThat(TmdbMapper.seriesStatus("In Production")).isEqualTo(SeriesStatus.IN_PRODUCTION);
		assertThat(TmdbMapper.seriesStatus("Planned")).isEqualTo(SeriesStatus.IN_PRODUCTION);
		assertThat(TmdbMapper.seriesStatus("Pilot")).isEqualTo(SeriesStatus.IN_PRODUCTION);
		assertThat(TmdbMapper.seriesStatus("Something new")).isNull();
		assertThat(TmdbMapper.seriesStatus(null)).isNull();
	}

	@Test
	void searchResultsOfBothTypes() {
		List<TmdbSearchHit> movies = mapper.searchHits(EntryType.MOVIE, client.search(EntryType.MOVIE, "heat"));
		assertThat(movies).extracting(TmdbSearchHit::tmdbId).containsExactly(949, 47088, 550000);
		assertThat(movies.getFirst().releaseDate()).isEqualTo(LocalDate.of(1995, 12, 15));
		assertThat(movies.getLast().releaseDate()).isNull();
		List<TmdbSearchHit> shows = mapper.searchHits(EntryType.SERIES,
				client.search(EntryType.SERIES, "breaking bad"));
		assertThat(shows).singleElement().satisfies(h -> {
			assertThat(h.title()).isEqualTo("Breaking Bad");
			assertThat(h.type()).isEqualTo(EntryType.SERIES);
			assertThat(h.releaseDate()).isEqualTo(LocalDate.of(2008, 1, 20));
		});
	}

}
