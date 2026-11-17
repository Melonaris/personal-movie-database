package com.pmdb.controller.dto.label;

import java.util.UUID;

/** Either label response shape: {@link LabelResponse} (normal mode) or {@link FullLabelResponse} (full mode). */
public sealed interface LabelView permits LabelResponse, FullLabelResponse {

	UUID id();

	String name();

}
