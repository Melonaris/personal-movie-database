package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.exception.NotFoundException;
import com.pmdb.model.ChangelogVersion;
import com.pmdb.model.ChangelogVersion.Section;
import com.pmdb.model.SessionContext;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The changelog's parser and the per-mode answers of {@link ChangelogService}. */
class ChangelogServiceTest {

	private static final String NORMAL = """
			# Changelog

			Header text, not a version.
			- not an entry either

			## [Unreleased]
			### Added
			- Not released yet

			## [1.2.0] - 2026-12-01

			### Fixed
			- A fix

			### Added
			- A feature
			  that goes on here
			- Another one

			### Changed

			## [1.10.0] - 2026-12-05
			### Changed
			- Newest change

			## [1.1.0] - 2026-11-01
			""";

	private static final String FULL = """
			# Changelog (full mode)

			## [Unreleased]
			### Added
			- Full-only, not released yet

			## [1.2.0] - 2026-12-01
			### Added
			- Full-only feature
			### Security
			- Full-only section

			## [1.1.5] - 2026-11-15
			### Fixed
			- Full-only version
			""";

	@Test
	void parsesVersionsSectionsAndContinuedEntries() {
		List<ChangelogVersion> versions = ChangelogService.parse(NORMAL);

		// the header, Unreleased, the empty section and the empty 1.1.0 are left out
		assertThat(versions).containsExactly(
				new ChangelogVersion("1.2.0", "2026-12-01",
						List.of(new Section("Fixed", List.of("A fix")),
								new Section("Added", List.of("A feature that goes on here", "Another one")))),
				new ChangelogVersion("1.10.0", "2026-12-05",
						List.of(new Section("Changed", List.of("Newest change")))));
	}

	@Test
	void normalModeGetsOnlyTheNormalFileNewestFirstInTheUsualSectionOrder() {
		List<ChangelogVersion> normal = new ChangelogService(NORMAL, FULL).changelog(SessionContext.NORMAL);

		assertThat(normal).extracting(ChangelogVersion::version).containsExactly("1.10.0", "1.2.0");
		assertThat(normal.get(1).sections()).extracting(Section::title).containsExactly("Added", "Fixed");
		assertThat(normal.toString()).doesNotContain("Full-only");
	}

	@Test
	void normalModeIsTheSameWithOrWithoutTheFullFile() {
		assertThat(new ChangelogService(NORMAL, FULL).changelog(SessionContext.NORMAL))
			.isEqualTo(new ChangelogService(NORMAL, null).changelog(SessionContext.NORMAL))
			.isEqualTo(new ChangelogService(NORMAL, "").changelog(SessionContext.NORMAL));
	}

	@Test
	void fullModeMergesTheFullFilePerVersion() {
		List<ChangelogVersion> full = new ChangelogService(NORMAL, FULL).changelog(SessionContext.FULL);

		// the full file's Unreleased entries are left out like the normal file's
		assertThat(full).extracting(ChangelogVersion::version).containsExactly("1.10.0", "1.2.0", "1.1.5");
		assertThat(full.toString()).doesNotContain("released yet");
		assertThat(full.get(1)).isEqualTo(new ChangelogVersion("1.2.0", "2026-12-01",
				List.of(new Section("Added", List.of("A feature that goes on here", "Another one", "Full-only feature")),
						new Section("Fixed", List.of("A fix")), new Section("Security", List.of("Full-only section")))));
		assertThat(full.get(2)).isEqualTo(new ChangelogVersion("1.1.5", "2026-11-15",
				List.of(new Section("Fixed", List.of("Full-only version")))));
	}

	@Test
	void theNormalFilesDateWinsAndAMissingOneIsTakenFromTheFullFile() {
		List<ChangelogVersion> merged = ChangelogService.merge(
				ChangelogService.parse("## [2.0.0]\n### Added\n- a\n## [1.0.0] - 2026-01-01\n### Added\n- b\n"),
				ChangelogService.parse("## [2.0.0] - 2026-02-02\n### Added\n- c\n## [1.0.0] - 1999-09-09\n### Added\n- d\n"));

		assertThat(merged).extracting(ChangelogVersion::date).containsExactly("2026-02-02", "2026-01-01");
	}

	@Test
	void onlyReleasedVersionsAreShownInBothModesAndAVersionWithoutDateHasAnEmptyOne() {
		String text = "## [1.0.0]\n### Added\n- old\n## [unreleased]\n### Added\n- new\n";
		ChangelogService service = new ChangelogService(text, "## [UNRELEASED]\n### Added\n- newer\n");

		assertThat(service.changelog(SessionContext.NORMAL))
			.containsExactly(new ChangelogVersion("1.0.0", "", List.of(new Section("Added", List.of("old")))));
		assertThat(service.changelog(SessionContext.FULL)).isEqualTo(service.changelog(SessionContext.NORMAL));
	}

	@Test
	void withoutTheNormalFileBothModesGetTheSame404() {
		ChangelogService service = new ChangelogService(null, FULL);

		assertThatThrownBy(() -> service.changelog(SessionContext.NORMAL)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> service.changelog(SessionContext.FULL)).isInstanceOf(NotFoundException.class);
	}

	@Test
	void readsTheFilesFromTheClasspath() {
		// the test classpath has stand-ins for the two files (src/test/resources/changelog/)
		ChangelogService service = new ChangelogService();

		assertThat(service.changelog(SessionContext.NORMAL).toString()).contains("The changelog page")
			.doesNotContain("zzsecret");
		assertThat(service.changelog(SessionContext.FULL).toString()).contains("The changelog page", "zzsecret");
	}

}
