package com.pmdb.controller.dto.label;

import java.util.UUID;

/** A tag or genre in full mode, with its own hidden flag. */
public record FullLabelResponse(UUID id, String name, boolean hidden) implements LabelView {
}
