package com.pmdb.controller.dto.label;

import java.util.UUID;

/** A tag or genre in normal mode. Has no {@code hidden} property at all. */
public record LabelResponse(UUID id, String name) implements LabelView {
}
