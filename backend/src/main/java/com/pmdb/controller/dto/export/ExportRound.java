package com.pmdb.controller.dto.export;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A ranking round of the export (step 23.6, file version 7; plan.md → Feature 14 "Export, import and demo"): its id,
 * when it was submitted and its 5 places by place. {@code entry} is the {@code id} of an entry of the file; place 1 is
 * best, tied entries share a place (1, 2, 2, 4, 5). One shape for both modes.
 */
public record ExportRound(UUID id, Instant submittedAt, List<Place> places) {

	public record Place(UUID entry, int place) {
	}

}
