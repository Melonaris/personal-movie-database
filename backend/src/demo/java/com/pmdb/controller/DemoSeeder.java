package com.pmdb.controller;

import com.pmdb.controller.dto.export.ImportRequest;
import com.pmdb.controller.mapper.ImportMapper;
import com.pmdb.model.DemoSeed;
import com.pmdb.model.SessionContext;
import com.pmdb.service.DemoService;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Seeds the demo's test data at startup, only into an empty database (demo build only; plan.md → Feature 10 "Test
 * data", docs/architecture.md → "Demo build"). The data is the app's own export file {@value #SEED} read like an import
 * request and mapped like {@code ImportController} does; {@value #TRASH} lists the positions that start in the trash.
 * <p>
 * {@code app.demo.seed=false} turns the startup seed off (the demo test run sets it, so the demo tests that expect an
 * empty database keep working; the seed tests call {@link #load()} and the service directly, or switch it on).
 * {@code POST /api/demo/reset} uses {@link #load()} too.
 */
@Component
public class DemoSeeder implements ApplicationRunner {

	public static final String SEED = "demo/seed.json";

	public static final String TRASH = "demo/seed-trash.json";

	private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);

	private final ObjectMapper json;

	private final ImportMapper mapper;

	private final DemoService demo;

	private final boolean enabled;

	public DemoSeeder(ObjectMapper json, ImportMapper mapper, DemoService demo,
			@Value("${app.demo.seed:true}") boolean enabled) {
		this.json = json;
		this.mapper = mapper;
		this.demo = demo;
		this.enabled = enabled;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (!enabled) {
			return;
		}
		boolean seeded = demo.seedIfEmpty(load());
		log.info(seeded ? "Demo data seeded." : "Demo data not seeded: the database already has entries.");
	}

	/** The seed files, read and mapped (a full session reads {@code hidden}); a broken file stops the caller. */
	public DemoSeed load() {
		ImportRequest request = read(SEED, ImportRequest.class);
		SeedTrash trash = read(TRASH, SeedTrash.class);
		return new DemoSeed(mapper.toImported(SessionContext.FULL, request), trash.positions());
	}

	/** {@code demo/seed-trash.json}: the positions of the seed's entries that start in the trash. */
	public record SeedTrash(List<Integer> positions) {
	}

	private <T> T read(String resource, Class<T> type) {
		try (InputStream in = new ClassPathResource(resource).getInputStream()) {
			return json.readValue(in, type);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Can't read the demo seed " + resource, e);
		}
	}

}
