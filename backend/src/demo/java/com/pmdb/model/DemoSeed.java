package com.pmdb.model;

import java.util.List;

/**
 * The demo's test data (demo build only; docs/architecture.md → "Demo build"): the entries of {@code demo/seed.json} as
 * an import file, and the positions of those entries (in the file's order) that are moved to the trash after the import
 * ({@code demo/seed-trash.json}).
 */
public record DemoSeed(ImportFile file, List<Integer> trashPositions) {

	public DemoSeed {
		trashPositions = trashPositions == null ? List.of() : List.copyOf(trashPositions);
	}

}
