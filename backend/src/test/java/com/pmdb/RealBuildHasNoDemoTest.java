package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * The real build's main classes and resources (what the jar packages, {@code target/classes}) have no class or file of
 * the demo build: no path with {@code demo} in it, ignoring case (docs/architecture.md → "Demo build"; the real Docker
 * build checks the jar itself the same way). Not in the demo profile's run, which compiles the demo sources on purpose.
 */
class RealBuildHasNoDemoTest {

	private static final String MARKER = "demo";

	/** The paths below {@code root} (relative, with {@code /}) that contain the marker, ignoring case. */
	static List<String> markedPaths(Path root) throws IOException {
		try (Stream<Path> paths = Files.walk(root)) {
			return paths.filter(path -> !path.equals(root))
				.map(path -> root.relativize(path).toString().replace('\\', '/'))
				.filter(path -> path.toLowerCase(Locale.ROOT).contains(MARKER))
				.sorted()
				.toList();
		}
	}

	@Test
	@DisabledIfSystemProperty(named = "pmdb.demo", matches = "true")
	void theMainClassesAndResourcesHaveNoDemoPath() throws IOException, URISyntaxException {
		Path main = Path.of(BackendApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		assertThat(main).as("the main output directory").isDirectory();
		assertThat(main.resolve("com/pmdb/BackendApplication.class")).exists();
		assertThat(main.resolve("application.yml")).exists();
		assertThat(markedPaths(main)).as("main classes and resources of the real build with '" + MARKER + "' in the path"
				+ " (left over in target/ from a profile run? ./mvnw clean test)")
			.isEmpty();
	}

	/** The search finds the marker in any case, in a file name or a folder name. */
	@Test
	void theSearchFindsAPlantedFile(@TempDir Path root) throws IOException {
		Files.createDirectories(root.resolve("com/pmdb/controller"));
		Files.writeString(root.resolve("com/pmdb/controller/EntryController.class"), "");
		Files.writeString(root.resolve("application.yml"), "");
		assertThat(markedPaths(root)).isEmpty();

		Files.writeString(root.resolve("com/pmdb/controller/DemoThing.class"), "");
		Files.createDirectories(root.resolve("DEMO"));
		Files.writeString(root.resolve("DEMO/seed.json"), "");
		assertThat(markedPaths(root)).containsExactly("DEMO", "DEMO/seed.json", "com/pmdb/controller/DemoThing.class");
	}

}
