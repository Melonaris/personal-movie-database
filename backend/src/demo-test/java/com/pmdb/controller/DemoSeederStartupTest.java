package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The startup seeder ({@code DemoSeeder} is an {@code ApplicationRunner}) switched on: it seeds an empty database once
 * and leaves a database that has entries alone. The demo test run turns it off ({@code app.demo.seed=false} in the pom's
 * demo profile, so the other demo tests see an empty database; {@code DemoSeedTest} checks that it is off there); this
 * class switches it on. The runner is called by hand: the context's own startup run happened before the test wiped the
 * database.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "app.demo.seed=true")
class DemoSeederStartupTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	DemoSeeder seeder;

	@BeforeEach
	void setUp() {
		TestData.wipe(jdbc);
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private int entries() {
		return jdbc.queryForObject("select count(*) from entry", Integer.class);
	}

	@Test
	void seedsAnEmptyDatabaseOnceAndNeverAgain() throws Exception {
		assertThat(entries()).isZero();
		seeder.run(null);
		assertThat(entries()).isEqualTo(DemoSeedTest.ENTRIES);
		assertThat(jdbc.queryForObject("select count(*) from entry where deleted_at is not null", Integer.class))
			.isEqualTo(DemoSeedTest.TRASHED);

		// the trash is part of "has entries": emptied by hand, the live ones still count
		jdbc.update("delete from entry where deleted_at is not null");
		assertThat(entries()).isEqualTo(DemoSeedTest.LIVE);
		seeder.run(null);
		assertThat(entries()).as("a demo that has data is not seeded again").isEqualTo(DemoSeedTest.LIVE);
	}

}
