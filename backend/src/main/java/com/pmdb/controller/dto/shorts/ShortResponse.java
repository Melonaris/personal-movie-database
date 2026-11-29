package com.pmdb.controller.dto.shorts;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/**
 * One short of an entry (step 30): {@code video} is the stored key (the bare YouTube key or {@code instagram:<code>}),
 * {@code title} YouTube's title when one was read (absent otherwise). The same in both modes.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ShortResponse(UUID id, String video, String title) {
}
