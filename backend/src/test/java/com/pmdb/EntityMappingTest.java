package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.model.entity.AuthSession;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Person;
import com.pmdb.model.entity.FieldDefinition;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.model.field.AppliesTo;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

/** Every entity round-trips through the real schema (ddl-auto=validate already checked the columns at startup). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class EntityMappingTest {

	@Autowired
	EntityManager em;

	@Test
	void entryWithLinksAndMarkersRoundTrips() {
		Tag tag = new Tag("comfort watch", false);
		Genre genre = new Genre(18, "Drama");
		em.persist(tag);
		em.persist(genre);
		Entry movie = new Entry(EntryType.MOVIE, "Heat");
		movie.setStatus(EntryStatus.WATCHED);
		movie.setReleaseDate(LocalDate.of(1995, 12, 15));
		movie.setRuntimeMinutes(170);
		movie.setTmdbId(949);
		movie.getTags().add(tag);
		movie.getGenres().add(genre);
		movie.addUnknownMarker("originalTitle");
		em.persist(movie);
		em.persist(new WatchEvent(movie, LocalDate.of(2024, 1, 2), "cinema"));
		em.flush();
		em.clear();

		Entry loaded = em.find(Entry.class, movie.getId());
		assertThat(loaded.getTitle()).isEqualTo("Heat");
		assertThat(loaded.getStatus()).isEqualTo(EntryStatus.WATCHED);
		assertThat(loaded.getReleaseDate()).isEqualTo(LocalDate.of(1995, 12, 15));
		assertThat(loaded.getRuntimeMinutes()).isEqualTo(170);
		assertThat(loaded.isHidden()).isFalse();
		assertThat(loaded.getCreatedAt()).isNotNull();
		assertThat(loaded.getUpdatedAt()).isNotNull();
		assertThat(loaded.getTags()).extracting(Tag::getName).containsExactly("comfort watch");
		assertThat(loaded.getGenres()).extracting(Genre::getTmdbGenreId).containsExactly(18);
		assertThat(loaded.getUnknownFields()).containsExactly("originalTitle");
		assertThat(em.createQuery("select w from WatchEvent w where w.entry.id = :id", WatchEvent.class)
				.setParameter("id", movie.getId()).getSingleResult().getNote()).isEqualTo("cinema");
	}

	@Test
	void seriesWithSeasonsAndWatchthroughRoundTrips() {
		Entry series = new Entry(EntryType.SERIES, "Lost");
		series.setSeriesStatus(SeriesStatus.ENDED);
		em.persist(series);
		em.persist(new SeriesSeason(series.getId(), 1, 24));
		em.persist(new SeriesSeason(series.getId(), 2, 23));
		Watchthrough wt = new Watchthrough(series, LocalDate.of(2024, 3, 1));
		wt.setCurrentSeason(2);
		wt.setCurrentEpisode(5);
		em.persist(wt);
		em.flush();
		em.clear();

		Long total = em.createQuery("select sum(s.episodeCount) from SeriesSeason s where s.entry.id = :id", Long.class)
				.setParameter("id", series.getId()).getSingleResult();
		assertThat(total).isEqualTo(47);
		Watchthrough loaded = em.find(Watchthrough.class, wt.getId());
		assertThat(loaded.getStatus()).isEqualTo(WatchthroughStatus.IN_PROGRESS);
		assertThat(loaded.getCurrentSeason()).isEqualTo(2);
		assertThat(em.find(Entry.class, series.getId()).getSeriesStatus()).isEqualTo(SeriesStatus.ENDED);
	}

	@Test
	void actorsAndRolesRoundTrip() {
		Entry movie = new Entry(EntryType.MOVIE, "Dr. Strangelove");
		em.persist(movie);
		Person sellers = new Person(12446, "Peter Sellers", "/profile.jpg");
		sellers.setPictureUrl("https://example.org/sellers.jpg");
		em.persist(sellers);
		em.persist(new CastRole(movie, sellers, "Group Capt. Lionel Mandrake", false, 0, null, "abc#1"));
		em.persist(new CastRole(movie, sellers, "Dr. Strangelove", true, 0, null, "abc#3"));
		em.flush();
		em.clear();

		List<CastRole> roles = em
			.createQuery("select r from CastRole r join fetch r.person where r.entry.id = :id order by r.tmdbRoleKey",
					CastRole.class)
			.setParameter("id", movie.getId())
			.getResultList();
		assertThat(roles).extracting(CastRole::getCharacterName)
			.containsExactly("Group Capt. Lionel Mandrake", "Dr. Strangelove");
		assertThat(roles).extracting(CastRole::isVoice).containsExactly(false, true);
		assertThat(roles.getFirst().getBillingOrder()).isZero();
		assertThat(roles.getFirst().getEpisodeCount()).isNull();
		assertThat(roles.getFirst().getCreatedAt()).isNotNull();
		Person loaded = roles.getFirst().getPerson();
		assertThat(loaded.getId()).isEqualTo(roles.get(1).getPerson().getId());
		assertThat(loaded.getTmdbPersonId()).isEqualTo(12446);
		assertThat(loaded.getName()).isEqualTo("Peter Sellers");
		assertThat(loaded.getPictureUrl()).isEqualTo("https://example.org/sellers.jpg");
		assertThat(loaded.getTmdbProfilePath()).isEqualTo("/profile.jpg");
		assertThat(loaded.isHidden()).isFalse();
		assertThat(loaded.getCreatedAt()).isNotNull();
	}

	@Test
	void fieldDefinitionsAndSessionsAreMapped() {
		FieldDefinition status = em.find(FieldDefinition.class, "status");
		assertThat(status.getAppliesTo()).isEqualTo(AppliesTo.ALL);
		assertThat(status.isNeedsInput()).isTrue();
		assertThat(status.getAddedInVersion()).isEqualTo(1);

		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		em.persist(new AuthSession("a".repeat(64), true, now, now.plus(8, ChronoUnit.HOURS)));
		em.flush();
		em.clear();
		assertThat(em.find(AuthSession.class, "a".repeat(64)).isFullAccess()).isTrue();
	}

}
