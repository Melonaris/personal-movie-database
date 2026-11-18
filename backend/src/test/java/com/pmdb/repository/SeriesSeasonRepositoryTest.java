package com.pmdb.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.security.SessionContext;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** {@link SeriesSeasonRepository#replace} inside one transaction (review R13). Each test rolls back. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class SeriesSeasonRepositoryTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	SeriesSeasonRepository seasons;

	private UUID series(boolean hidden, int... episodeCounts) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, hidden) values (?, 'SERIES', 'Some series', ?)", id, hidden);
		for (int i = 0; i < episodeCounts.length; i++) {
			jdbc.update("insert into series_season values (?, ?, ?)", id, i + 1, episodeCounts[i]);
		}
		return id;
	}

	private List<String> rows(UUID id) {
		return jdbc.queryForList("select season_number || ':' || episode_count from series_season where entry_id = ?"
				+ " order by season_number", String.class, id);
	}

	@Test
	void seasonsLoadedEarlierInTheTransactionCanBeReplaced() {
		UUID id = series(false, 10, 8);
		assertThat(seasons.findForEntry(SessionContext.NORMAL, id)).hasSize(2); // now managed

		seasons.replace(SessionContext.NORMAL, id,
				List.of(new SeriesSeason(id, 1, 12), new SeriesSeason(id, 2, 9), new SeriesSeason(id, 3, 5)));
		seasons.flush();

		assertThat(rows(id)).containsExactly("1:12", "2:9", "3:5");
	}

	@Test
	void replacingWithoutLoadingFirstStillWorks() {
		UUID id = series(true, 10, 8);
		seasons.replace(SessionContext.FULL, id, List.of(new SeriesSeason(id, 2, 7)));
		seasons.flush();
		assertThat(rows(id)).containsExactly("2:7");
		assertThat(seasons.findForEntry(SessionContext.FULL, id)).extracting(SeriesSeason::getEpisodeCount)
			.containsExactly(7);
	}

}
