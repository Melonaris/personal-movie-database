package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.CastMember;
import com.pmdb.model.TmdbValues.CompanyRef;
import com.pmdb.model.TmdbValues.ComposerRef;
import com.pmdb.model.TmdbValues.FilmmakerRef;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.TmdbValues.KeywordRef;
import com.pmdb.model.TmdbValues.Role;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.model.tmdb.TmdbAggregateCredits;
import com.pmdb.model.tmdb.TmdbCompany;
import com.pmdb.model.tmdb.TmdbCredits;
import com.pmdb.model.tmdb.TmdbKeywords;
import com.pmdb.model.tmdb.TmdbMovie;
import com.pmdb.model.tmdb.TmdbSeries;
import com.pmdb.model.tmdb.TmdbVideos;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** TMDB responses (the recorded WireMock fixtures and the edge cases derived from them) to field values. */
class TmdbMapperTest {

	static WireMockServer tmdb;

	static TmdbClient client;

	final TmdbMapper mapper = new TmdbMapper(TestTmdb.RELEASED);

	@BeforeAll
	static void start() {
		tmdb = TmdbWireMockConfiguration.startServer();
		client = new TmdbClient(TmdbWireMockConfiguration.properties(tmdb, TmdbWireMockConfiguration.TEST_KEY),
				RestClient.builder(), TestTmdb.RELEASED, TestTmdb.JSON);
	}

	@AfterAll
	static void stop() {
		tmdb.stop();
	}

	@Test
	void aMovieMapsToTheCommonFieldsPlusRuntime() {
		TmdbValues v = mapper.movie(client.movie(false,949));
		assertThat(v.type()).isEqualTo(EntryType.MOVIE);
		assertThat(v.tmdbId()).isEqualTo(949);
		assertThat(v.title()).isEqualTo("Heat");
		assertThat(v.originalTitle()).isEqualTo("Heat");
		assertThat(v.releaseDate()).isEqualTo(LocalDate.of(1995, 12, 15));
		assertThat(v.description()).startsWith("Obsessive master thief");
		assertThat(v.posterPath()).isEqualTo("/umSVjVdbVwtx5ryCA2QXL44Durm.jpg");
		assertThat(v.runtimeMinutes()).isEqualTo(170);
		assertThat(v.genres()).containsExactly(new GenreRef(80, "Crime"), new GenreRef(18, "Drama"),
				new GenreRef(28, "Action"));
		assertThat(v.seriesStatus()).isNull();
		assertThat(v.seasons()).isNull();
	}

	/** Step 10: either content flag counts; a title without the flags (older TMDB answers) counts as not flagged. */
	@Test
	void adultOrSoftcoreIsEitherOfTmdbsContentFlags() {
		assertThat(mapper.movie(client.movie(true, 990100)).adultOrSoftcore()).isTrue();
		assertThat(mapper.movie(client.movie(true, 990101)).adultOrSoftcore()).isTrue();
		assertThat(mapper.series(client.series(true, 990110)).adultOrSoftcore()).isTrue();
		assertThat(mapper.movie(client.movie(true, 949)).adultOrSoftcore()).isFalse();
		assertThat(mapper.series(client.series(true, 1396)).adultOrSoftcore()).isFalse();
		assertThat(mapper.movie(new TmdbMovie(5, "No flags", null, null, null, null, null, null, null, null, null, null, null, null))
			.adultOrSoftcore()).isFalse();
	}

	@Test
	void aSeriesMapsSeasonsWithoutSpecialsAndTheAiringStatus() {
		TmdbValues bb = mapper.series(client.series(false,1396));
		assertThat(bb.type()).isEqualTo(EntryType.SERIES);
		assertThat(bb.title()).isEqualTo("Breaking Bad");
		assertThat(bb.releaseDate()).isEqualTo(LocalDate.of(2008, 1, 20));
		assertThat(bb.seriesStatus()).isEqualTo(SeriesStatus.ENDED);
		assertThat(bb.runtimeMinutes()).isNull();
		assertThat(bb.seasons()).containsExactly(new SeasonInfo(1, 7), new SeasonInfo(2, 13), new SeasonInfo(3, 13),
				new SeasonInfo(4, 13), new SeasonInfo(5, 16));
		assertThat(bb.seasons().stream().mapToInt(SeasonInfo::episodeCount).sum()).isEqualTo(62);
		assertThat(bb.genreNames()).containsExactly("Drama", "Crime");

		TmdbValues tlou = mapper.series(client.series(false,100088));
		assertThat(tlou.seriesStatus()).isEqualTo(SeriesStatus.RETURNING);
		assertThat(tlou.seasons()).containsExactly(new SeasonInfo(1, 9), new SeasonInfo(2, 7));
		// derived: the same with a season 3 announced without episodes yet
		assertThat(mapper.series(client.series(false,990002)).seasons()).containsExactly(new SeasonInfo(1, 9),
				new SeasonInfo(2, 7));
	}

	/** Step 35: announced episodes don't count, nor a season without a released one. */
	@Test
	void aRunningSeriesCountsOnlyItsReleasedEpisodes() {
		assertThat(mapper.series(client.series(false, 990201)).seasons()).containsExactly(new SeasonInfo(1, 3),
				new SeasonInfo(2, 3));
		List<SeasonInfo> many = mapper.series(client.series(false, 990202)).seasons();
		assertThat(many).hasSize(22).allSatisfy(s -> assertThat(s.episodeCount()).isEqualTo(2));
	}

	@Test
	void aSeriesWithoutSeasonDataHasNoSeasonsAndNoStatus() {
		TmdbValues v = mapper.series(client.series(false,990001));
		assertThat(v.title()).isEqualTo("Breaking Bad (no season data)");
		assertThat(v.seasons()).isNull();
		assertThat(v.seriesStatus()).isNull();
		assertThat(v.genreNames()).containsExactly("Drama", "Crime");
	}

	@Test
	void whatTmdbDoesNotKnowIsNull() {
		TmdbValues v = mapper.movie(client.movie(false,550000));
		assertThat(v.title()).isEqualTo("Untitled Short");
		assertThat(v.releaseDate()).isNull();
		assertThat(v.description()).isNull();
		assertThat(v.posterPath()).isNull();
		assertThat(v.runtimeMinutes()).isNull();
		assertThat(v.genres()).isEmpty();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Cast (step 13, plan.md → Feature 5 "Source: TMDB credits"), on the recordings and the derived two-credit movie
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void aMoviesCastIsSortedByBillingOrderWithOneRolePerCredit() {
		List<CastMember> cast = mapper.movie(client.movie(false, 949)).cast();
		assertThat(cast).hasSize(90);
		assertThat(cast).extracting(CastMember::order).isSortedAccordingTo(Comparator.naturalOrder());
		assertThat(cast.subList(0, 3)).extracting(CastMember::name)
			.containsExactly("Al Pacino", "Robert De Niro", "Val Kilmer");
		CastMember pacino = cast.getFirst();
		assertThat(pacino.tmdbPersonId()).isEqualTo(1158);
		assertThat(pacino.order()).isZero();
		assertThat(pacino.profilePath()).isEqualTo("/m8HAAjq1T75JypKk0v1FFQn4ysZ.jpg");
		assertThat(pacino.roles()).containsExactly(new Role("Lt. Vincent Hanna", false, null));
	}

	@Test
	void severalCharactersInOneTextAreOneRoleEach() {
		CastMember sellers = mapper.movie(client.movie(false, 935)).cast().getFirst();
		assertThat(sellers.name()).isEqualTo("Peter Sellers");
		assertThat(sellers.roles()).containsExactly(
				new Role("Group Capt. Lionel Mandrake", false, null),
				new Role("President Merkin Muffley", false, null),
				new Role("Dr. Strangelove", false, null));
		// the server finds the actor again by TMDB person id (review R60: actor and character identify a role)
		assertThat(mapper.movie(client.movie(true, 935)).castMember(sellers.tmdbPersonId()))
			.hasValueSatisfying(m -> assertThat(m.roles()).isEqualTo(sellers.roles()));
		assertThat(mapper.movie(client.movie(true, 935)).castMember(1)).isEmpty();
	}

	/** Derived edge fixture: TMDB's other form, one person with two credits (see TmdbFixtureRecorder). */
	@Test
	void twoCreditsOfOnePersonAreOneActorWithTheLowestOrder() {
		List<CastMember> cast = mapper.movie(client.movie(false, 990200)).cast();
		assertThat(cast).hasSize(22).extracting(CastMember::name).containsOnlyOnce("Peter Sellers");
		CastMember sellers = cast.getFirst();
		assertThat(sellers.name()).isEqualTo("Peter Sellers");
		assertThat(sellers.order()).isZero();
		assertThat(sellers.roles()).containsExactly(
				new Role("Group Capt. Lionel Mandrake", false, null),
				new Role("President Merkin Muffley", false, null),
				new Role("Dr. Strangelove", false, null));
	}

	/** Review R60: a role is its actor and its character, so a character TMDB repeats for one actor is one role. */
	@Test
	void aCharacterRepeatedForOneActorIsOneRole() {
		TmdbCredits credits = new TmdbCredits(List.of(new TmdbCredits.Credit(7, "Actor", "Hanna (voice)", 0, false, null),
				new TmdbCredits.Credit(7, "Actor", " HANNA  / Other", 1, false, null),
				new TmdbCredits.Credit(8, "Someone else", "Hanna", 2, false, null)));
		List<CastMember> cast = mapper
			.movie(new TmdbMovie(5, "Made up", null, null, null, null, null, null, null, null, credits, null, null, null))
			.cast();
		assertThat(cast.getFirst().roles()).containsExactly(new Role("Hanna", true, null), new Role("Other", false, null));
		assertThat(cast.get(1).roles()).containsExactly(new Role("Hanna", false, null));
	}

	@Test
	void voiceTokensAreRemovedAndSuggestVoicePerCharacter() {
		List<CastMember> toyStory = mapper.movie(client.movie(false, 862)).cast();
		assertThat(toyStory.getFirst().name()).isEqualTo("Tom Hanks");
		assertThat(toyStory.getFirst().roles()).singleElement()
			.isEqualTo(new Role("Woody", true, null));
		// "Shark / Rocky Gibraltar (voice)": the token is in the second part only (plan.md: per split part)
		CastMember angel = toyStory.stream().filter(m -> m.name().equals("Jack Angel")).findFirst().orElseThrow();
		assertThat(angel.roles()).containsExactly(new Role("Shark", false, null),
				new Role("Rocky Gibraltar", true, null));
	}

	@Test
	void aSeriesCastHasOneRolePerTmdbRoleWithItsEpisodeCount() {
		List<CastMember> cast = mapper.series(client.series(false, 61617)).cast();
		assertThat(cast).hasSize(28);
		assertThat(cast.getFirst().name()).isEqualTo("Elijah Wood");
		assertThat(cast.getFirst().roles()).containsExactly(new Role("Wirt", true, 10));
		assertThat(member(cast, "John Cleese").roles()).containsExactly(
				new Role("Adelaide", true, 1),
				new Role("Quincy Endicott", true, 1));
		// every "(voice)" token goes, also in the middle; spaces tidied
		assertThat(member(cast, "Sam Marin").roles()).contains(new Role("Hay Wagon Driver (uncredited)", true, 1));
		// a split series role: its parts share the episode count; "Sara" again (from "Sara / Additional Voices") is
		// the same character of the same actor, so it is one role, the first (review R60)
		assertThat(member(cast, "Emily Brundige").roles()).containsExactly(new Role("Sara", true, 1),
				new Role("Additional Voices", true, 1));

		List<CastMember> bb = mapper.series(client.series(false, 1396)).cast();
		assertThat(bb.getFirst().roles()).containsExactly(new Role("Walter White", false, 62));
		assertThat(bb).extracting(CastMember::order).isSortedAccordingTo(Comparator.naturalOrder());
	}

	/** Decision D3: TMDB's profile photo is read for every cast member, also one TMDB flags adult. */
	@Test
	void aCastMemberTmdbFlagsAdultKeepsItsProfilePath() {
		List<CastMember> bb = mapper.series(client.series(false, 1396)).cast();
		assertThat(member(bb, "Eric Price").profilePath()).isEqualTo("/ubz1x3b3osigzaaitLuGnofDE.jpg");
		assertThat(member(bb, "Bryan Cranston").profilePath()).isEqualTo("/7Jahy5LZX2Fo8fGJltMreAI49hC.jpg");
	}

	@Test
	void absentCreditsAreAnEmptyCastAndBrokenItemsAreDropped() {
		assertThat(mapper.movie(client.movie(true, 990100)).cast()).isEmpty();
		assertThat(mapper.series(client.series(true, 990110)).cast()).isEmpty();
		assertThat(mapper.movie(client.movie(false, 550000)).cast()).isEmpty();

		TmdbCredits credits = new TmdbCredits(List.of(new TmdbCredits.Credit(null, "No id", "x", 0, false, null),
				new TmdbCredits.Credit(7, " ", "x", 1, false, null),
				new TmdbCredits.Credit(9, "Later", "", null, false, "not-a-path"),
				new TmdbCredits.Credit(10, "Only voice", "(Voice)", 3, false, "/ok.jpg"),
				new TmdbCredits.Credit(11, "Adult", "x", 4, true, "/adult.jpg")));
		List<CastMember> cast = mapper
			.movie(new TmdbMovie(5, "Made up", null, null, null, null, null, null, null, null, credits, null, null, null))
			.cast();
		assertThat(cast).extracting(CastMember::name).containsExactly("Only voice", "Adult", "Later");
		assertThat(cast.getFirst().roles()).containsExactly(new Role(null, true, null));
		assertThat(cast.getFirst().profilePath()).isEqualTo("/ok.jpg");
		assertThat(cast.get(1).profilePath()).isEqualTo("/adult.jpg");
		assertThat(cast.get(2).roles()).containsExactly(new Role(null, false, null));
		assertThat(cast.get(2).profilePath()).as("not a path the schema accepts").isNull();
		assertThat(mapper.movie(new TmdbMovie(5, "x", null, null, null, null, null, null, null, null,
				new TmdbCredits(null), null, null, null)).cast()).isEmpty();
		assertThat(mapper.series(new TmdbSeries(6, "x", null, null, null, null, null, null, null, null, null,
				new TmdbAggregateCredits(List.of(new TmdbAggregateCredits.Member(1, "No roles", 0, List.of(), false,
						null))), null, null, null, null, null, null, null)).cast()).as("an actor without a role").isEmpty();
	}

	private static CastMember member(List<CastMember> cast, String name) {
		return cast.stream().filter(m -> m.name().equals(name)).findFirst().orElseThrow();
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
		List<TmdbSearchHit> movies = mapper.searchHits(EntryType.MOVIE, client.search(false, EntryType.MOVIE, "heat"));
		assertThat(movies).hasSize(20);
		assertThat(movies.getFirst().tmdbId()).isEqualTo(949);
		assertThat(movies.getFirst().releaseDate()).isEqualTo(LocalDate.of(1995, 12, 15));
		// TMDB sends "" for an unknown release date
		List<TmdbSearchHit> lotr = mapper.searchHits(EntryType.MOVIE,
				client.search(false, EntryType.MOVIE, "The Lord of the Rings"));
		assertThat(lotr.getFirst().tmdbId()).isEqualTo(120);
		assertThat(lotr).anySatisfy(h -> assertThat(h.releaseDate()).isNull());
		List<TmdbSearchHit> shows = mapper.searchHits(EntryType.SERIES,
				client.search(false, EntryType.SERIES, "breaking bad"));
		assertThat(shows).hasSize(5).first().satisfies(h -> {
			assertThat(h.title()).isEqualTo("Breaking Bad");
			assertThat(h.type()).isEqualTo(EntryType.SERIES);
			assertThat(h.releaseDate()).isEqualTo(LocalDate.of(2008, 1, 20));
		});
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Composers (step 15, plan.md → Feature 6 "Source: TMDB credits")
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void theComposerIsTheOriginalMusicComposerOfTheCrew() {
		// Heat: one "Original Music Composer" among many "Music Editor", "Musician", "Music Supervisor" credits
		assertThat(mapper.movie(client.movie(false, 949)).composers())
			.containsExactly(new ComposerRef(5581, "Elliot Goldenthal"));
		// Toy Story: Randy Newman is also "Songs"; he is listed once
		assertThat(mapper.movie(client.movie(false, 862)).composers())
			.containsExactly(new ComposerRef(7885, "Randy Newman"));
		// LOTR: "Songs" and "Additional Music" are other people
		assertThat(mapper.movie(client.movie(false, 120)).composers()).containsExactly(new ComposerRef(117, "Howard Shore"));
	}

	@Test
	void aSeriesListsItsComposersByEpisodeCount() {
		// The Last of Us: two "Original Music Composer"s (16 and 9 episodes); David Fleming's "Additional Music" (7) is
		// not what counts
		assertThat(mapper.series(client.series(false, 100088)).composers()).containsExactly(
				new ComposerRef(278, "Gustavo Santaolalla"), new ComposerRef(1639821, "David Fleming"));
		assertThat(mapper.series(client.series(false, 1396)).composers())
			.containsExactly(new ComposerRef(1280070, "Dave Porter"));
	}

	@Test
	void withoutAnOriginalMusicComposerTheSoundDepartmentsMusicCounts() {
		// The Rehearsal lists its two composers as "Music" (Sound); "Songs" is someone else
		assertThat(mapper.series(client.series(false, 61617)).composers()).containsExactly(
				new ComposerRef(2726693, "Josh Kaufman"), new ComposerRef(2726692, "Justin Rubenstein"));
	}

	@Test
	void crewWithoutIdNameOrJobIsDroppedAndOtherDepartmentsMusicIsNot() {
		TmdbCredits credits = new TmdbCredits(List.of(), List.of(
				new TmdbCredits.CrewCredit(null, "No id", "Sound", "Original Music Composer"),
				new TmdbCredits.CrewCredit(1, " ", "Sound", "Original Music Composer"),
				new TmdbCredits.CrewCredit(2, "No job", "Sound", null),
				new TmdbCredits.CrewCredit(3, "Crew music", "Crew", "Music")));
		TmdbMovie movie = new TmdbMovie(5, "T", null, null, null, null, null, null, null, null, credits, null, null, null);
		assertThat(mapper.movie(movie).composers()).isEmpty();
		TmdbCredits music = new TmdbCredits(List.of(), List.of(new TmdbCredits.CrewCredit(4, "  Sound Music  ", "sound",
				"music"), new TmdbCredits.CrewCredit(5, "x".repeat(310), "Sound", "original music composer")));
		assertThat(mapper.movie(new TmdbMovie(5, "T", null, null, null, null, null, null, null, null, music, null, null, null)).composers())
			.as("the composer job wins over Music; names are cut to 300")
			.containsExactly(new ComposerRef(5, "x".repeat(300)));
		assertThat(mapper.movie(new TmdbMovie(5, "T", null, null, null, null, null, null, null, null, null, null, null, null)).composers())
			.isEmpty();
	}

	// step 20: directors and creators (plan.md → Feature 11 "Source: TMDB")

	@Test
	void aMoviesDirectorsAreTheCrewWithJobDirectorInTmdbsOrder() {
		// The Matrix (603) as TMDB lists its Directing crew: two directors, then other Directing jobs
		TmdbCredits matrix = new TmdbCredits(List.of(), List.of(
				new TmdbCredits.CrewCredit(9339, "Lana Wachowski", "Directing", "Director"),
				new TmdbCredits.CrewCredit(1091, "Someone Assisting", "Directing", "Assistant Director"),
				new TmdbCredits.CrewCredit(9340, "Lilly Wachowski", "Directing", "Director"),
				new TmdbCredits.CrewCredit(1092, "A Co-Director", "Directing", "Co-Director"),
				new TmdbCredits.CrewCredit(9339, "Lana Wachowski", "Writing", "Screenplay")));
		TmdbValues v = mapper.movie(new TmdbMovie(603, "The Matrix", null, null, null, null, null, null, null, null,
				matrix, null, null, null));
		assertThat(v.directors()).containsExactly(new FilmmakerRef(9339, "Lana Wachowski"),
				new FilmmakerRef(9340, "Lilly Wachowski"));
		assertThat(v.creatorsIfCarried()).as("a movie has no creators").isNull();
		// the recorded titles: one director each; Heat's second unit and assistant directors are other people
		assertThat(mapper.movie(client.movie(false, 949)).directors()).containsExactly(new FilmmakerRef(638, "Michael Mann"));
		assertThat(mapper.movie(client.movie(false, 935)).directors())
			.containsExactly(new FilmmakerRef(240, "Stanley Kubrick"));
		assertThat(mapper.movie(client.movie(false, 550000)).directors()).as("no crew").isEmpty();
	}

	@Test
	void aSeriesCreatorsAreItsCreatedByInTmdbsOrder() {
		// Game of Thrones (1399)
		TmdbValues got = mapper.series(new TmdbSeries(1399, "Game of Thrones", null, null, null, null, null, null, null,
				null, null, null, null, List.of(new TmdbSeries.Creator(9813, "David Benioff"),
						new TmdbSeries.Creator(228068, "D.B. Weiss")), null, null, null, null, null));
		assertThat(got.creators()).containsExactly(new FilmmakerRef(9813, "David Benioff"),
				new FilmmakerRef(228068, "D.B. Weiss"));
		assertThat(got.directorsIfCarried()).as("a series' directors are not read").isNull();
		// the recorded fixtures carry created_by
		assertThat(mapper.series(client.series(false, 100088)).creators()).containsExactly(
				new FilmmakerRef(1295692, "Neil Druckmann"), new FilmmakerRef(35796, "Craig Mazin"));
		assertThat(mapper.series(client.series(false, 1396)).creators())
			.containsExactly(new FilmmakerRef(66633, "Vince Gilligan"));
		assertThat(mapper.series(new TmdbSeries(6, "x", null, null, null, null, null, null, null, null, null, null, null,
				null, null, null, null, null, null)).creators()).as("absent").isEmpty();
	}

	@Test
	void directorsAndCreatorsWithoutIdOrNameAreDroppedNamesCutAndEachPersonOnce() {
		TmdbCredits crew = new TmdbCredits(List.of(), java.util.Arrays.asList(null,
				new TmdbCredits.CrewCredit(null, "No id", "Directing", "Director"),
				new TmdbCredits.CrewCredit(1, " ", "Directing", "Director"),
				new TmdbCredits.CrewCredit(2, "x".repeat(310), "Directing", " Director "),
				new TmdbCredits.CrewCredit(2, "Twice", "Directing", "Director"),
				new TmdbCredits.CrewCredit(3, "Lower case", "Directing", "director")));
		assertThat(mapper.movie(new TmdbMovie(5, "T", null, null, null, null, null, null, null, null, crew, null, null, null))
			.directors()).containsExactly(new FilmmakerRef(2, "x".repeat(300)));
		assertThat(mapper.series(new TmdbSeries(6, "x", null, null, null, null, null, null, null, null, null, null, null,
				java.util.Arrays.asList(null, new TmdbSeries.Creator(0, "Zero"), new TmdbSeries.Creator(7, "  Seven "),
						new TmdbSeries.Creator(7, "Again")), null, null, null, null, null)).creators())
			.containsExactly(new FilmmakerRef(7, "Seven"));
	}

	// step 16: the trailer pick (plan.md → Feature 7 "Source: TMDB videos")

	@Test
	void theTrailerIsTheRecordedTitlesYoutubeTrailer() {
		assertThat(mapper.movie(client.movie(false, 949)).trailer()).as("Heat: one trailer among featurettes")
			.isEqualTo("14oNcFxiVaQ");
		assertThat(mapper.movie(client.movie(false, 120)).trailer()).as("LOTR: the official one, not the older fan ones")
			.isEqualTo("_nZdmwHrcnw");
		assertThat(mapper.movie(client.movie(false, 935)).trailer()).as("Dr. Strangelove: the newest of three official")
			.isEqualTo("XjLsIWZdWmc");
		assertThat(mapper.series(client.series(false, 100088)).trailer()).as("The Last of Us: the trailer, not the teaser")
			.isEqualTo("uLtkt8BonwM");
		assertThat(mapper.series(client.series(false, 1396)).trailer()).as("Breaking Bad: an unofficial one is enough")
			.isEqualTo("VFkjBy2b50Q");
		assertThat(mapper.series(client.series(false, 61617)).trailer())
			.as("Over the Garden Wall: the official 2016 trailer before the newer unofficial ones")
			.isEqualTo("36mAsVSH_-s");
	}

	@Test
	void theTrailerPickFollowsItsOrder() {
		assertThat(mapper.movie(client.movie(false, 990300)).trailer()).as("one video").isEqualTo("14oNcFxiVaQ");
		assertThat(mapper.movie(client.movie(false, 990303)).trailer())
			.as("official, then English, then newest; a bad key and a newer teaser are skipped")
			.isEqualTo("officialEn1");
		assertThat(mapper.movie(client.movie(false, 990304)).trailer()).as("a trailer without a language")
			.isEqualTo("noLanguage1");
	}

	@Test
	void noTrailerWithoutAYoutubeTrailer() {
		assertThat(mapper.movie(client.movie(false, 550000)).trailer()).as("no videos").isNull();
		assertThat(mapper.movie(client.movie(false, 990301)).trailer()).as("only teasers and others").isNull();
		assertThat(mapper.movie(client.movie(false, 990302)).trailer()).as("only a Vimeo trailer").isNull();
		assertThat(mapper.movie(client.movie(true, 990100)).trailer()).as("an older answer without videos").isNull();
		assertThat(mapper.series(client.series(false, 990001)).trailer()).as("derived series keep the videos")
			.isEqualTo("VFkjBy2b50Q");
	}

	@Test
	void theTrailerPickSkipsBrokenVideos() {
		TmdbVideos videos = new TmdbVideos(java.util.Arrays.asList(null,
				new TmdbVideos.Video(null, "YouTube", "Trailer", true, "en", null),
				new TmdbVideos.Video("abcdefghijk", null, "Trailer", true, "en", null),
				new TmdbVideos.Video("abcdefghijk", "YouTube", null, true, "en", null),
				new TmdbVideos.Video("abcdefghij", "YouTube", "Trailer", true, "en", null),
				new TmdbVideos.Video("lowercase_1", "youtube", "Trailer", null, null, null)));
		assertThat(TmdbMapper.trailer(videos)).as("site ignoring case; missing flags count as not official")
			.isEqualTo("lowercase_1");
		assertThat(TmdbMapper.trailer(new TmdbVideos(null))).isNull();
		assertThat(TmdbMapper.trailer(null)).isNull();
	}

	@Test
	void theTrailerPickNeverTakesANonYoutubeSite() {
		// TMDB stays YouTube-only (step 29, plan.md Feature 21 D2): a Dailymotion video, in whatever key form, is skipped
		TmdbVideos videos = new TmdbVideos(java.util.List.of(
				new TmdbVideos.Video("x8abc12", "Dailymotion", "Trailer", true, "en", null),
				new TmdbVideos.Video("dailymotion:x8abc12", "Dailymotion", "Trailer", true, "en", null),
				new TmdbVideos.Video("dailymotion:x8abc12", "YouTube", "Trailer", true, "en", null)));
		assertThat(TmdbMapper.trailer(videos)).isNull();
		assertThat(TmdbMapper.trailer(new TmdbVideos(java.util.List.of(
				new TmdbVideos.Video("x8abc12", "Dailymotion", "Trailer", true, "en", "2024-01-01T00:00:00.000Z"),
				new TmdbVideos.Video("dQw4w9WgXcQ", "YouTube", "Trailer", false, "en", null))))).isEqualTo("dQw4w9WgXcQ");
	}

	// step 21: studios and networks (plan.md → Feature 12 "Source: TMDB")

	@Test
	void studiosAreTheProductionCompaniesInTmdbsOrderAndNetworksAreForSeriesOnly() {
		TmdbValues heat = mapper.movie(client.movie(false, 949));
		assertThat(heat.studios()).containsExactly(new CompanyRef(174, "Warner Bros. Pictures"),
				new CompanyRef(508, "Regency Enterprises"), new CompanyRef(675, "Forward Pass"));
		assertThat(heat.networksIfCarried()).as("a movie has no networks").isNull();

		TmdbValues lastOfUs = mapper.series(client.series(false, 100088));
		assertThat(lastOfUs.studios()).extracting(CompanyRef::name).containsExactly("PlayStation Productions",
				"Sony Pictures Television", "Naughty Dog", "Word Games", "The Mighty Mint", "HBO");
		assertThat(lastOfUs.networks()).containsExactly(new CompanyRef(49, "HBO"));
		assertThat(mapper.series(client.series(false, 1396)).networks()).containsExactly(new CompanyRef(174, "AMC"));
	}

	@Test
	void companiesAreCleanedUpOnePerIdWithoutIdOrNameAndCutToTheLabelLength() {
		List<TmdbCompany> raw = java.util.Arrays.asList(null, new TmdbCompany(null, "No id"), new TmdbCompany(0, "Zero"),
				new TmdbCompany(3, "  "), new TmdbCompany(4, null), new TmdbCompany(7, "  Seven  "),
				new TmdbCompany(7, "Seven again"), new TmdbCompany(8, "x".repeat(310)));
		assertThat(TmdbMapper.companies(raw)).containsExactly(new CompanyRef(7, "Seven"),
				new CompanyRef(8, "x".repeat(300)));
		assertThat(TmdbMapper.companies(null)).isEmpty();
		TmdbSeries noCompanies = new TmdbSeries(6, "x", null, null, null, null, null, null, null, null, null, null,
				null, null, null, null, null, null, null);
		assertThat(mapper.series(noCompanies).studios()).as("absent").isEmpty();
		assertThat(mapper.series(noCompanies).networksIfCarried()).as("a series carries its (empty) networks")
			.isEmpty();
		assertThat(mapper.movie(new TmdbMovie(5, "T", null, null, null, null, null, null, null, null, null, null,
				List.of(new TmdbCompany(3, "Pixar")), null)).studios()).containsExactly(new CompanyRef(3, "Pixar"));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Keywords (step 34, plan.md → Feature 25)
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * A movie's {@code keywords.keywords} (edge fixture 990400): TMDB's order; names stripped; a case duplicate of a
	 * name, a repeated id, an item without id and one without (or with an empty) name are left out.
	 */
	@Test
	void aMoviesKeywordsInTmdbsOrderOnePerIdAndPerNameIgnoringCase() {
		List<KeywordRef> keywords = mapper.movie(client.movie(false, 990400)).keywords();
		assertThat(keywords).extracting(KeywordRef::name)
			.containsExactly("heist", "los angeles, california", "detective", "bank robbery", "shootout", "obsession",
					"cat and mouse", "career criminal", "neo-noir", "police", "betrayal", "crime epic", "showdown",
					"airport", "loneliness", "professional thief", "partner", "night", "remake");
		assertThat(keywords.getFirst()).isEqualTo(new KeywordRef(990401, "heist"));
		assertThat(keywords.get(4)).isEqualTo(new KeywordRef(990405, "shootout"));
	}

	/** A series' list is {@code keywords.results} (edge fixture 990003). */
	@Test
	void aSeriesKeywordsAreTmdbsResults() {
		assertThat(mapper.series(client.series(false, 990003)).keywords()).containsExactly(
				new KeywordRef(990451, "drug dealer"), new KeywordRef(990452, "chemistry teacher"),
				new KeywordRef(990453, "new mexico"), new KeywordRef(990455, "cancer"));
	}

	/** No {@code keywords} in TMDB's answer (the recorded fixtures predate step 34) or an empty list: none. */
	@Test
	void noKeywordsAreAnEmptyList() {
		assertThat(mapper.movie(client.movie(false, 949)).keywords()).isEmpty();
		assertThat(mapper.series(client.series(false, 1396)).keywords()).isEmpty();
		assertThat(TmdbMapper.keywords(new TmdbKeywords(List.of(), null))).isEmpty();
		assertThat(TmdbMapper.keywords(new TmdbKeywords(null, null))).isEmpty();
		assertThat(TmdbMapper.keywords(new TmdbKeywords(java.util.Arrays.asList(null, new TmdbKeywords.Keyword(0,
				"zero"), new TmdbKeywords.Keyword(3, "  ")), null))).isEmpty();
	}

	/** The keywords are no field: a diff side ({@code only}) never carries them. */
	@Test
	void aDiffSideCarriesNoKeywords() {
		TmdbValues v = mapper.movie(client.movie(false, 990400));
		assertThat(v.only(java.util.Set.of("title", "genre")).keywords()).isEmpty();
		assertThat(v.withGenres(List.of()).keywords()).isEqualTo(v.keywords());
	}

}
