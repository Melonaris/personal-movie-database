package com.pmdb.controller.dto.shorts;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A link looked up before it is added: {@code video} is the key it would be stored as, {@code title} YouTube's title
 * (absent when none could be read). The same in both modes.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ShortTitleResponse(String video, String title) {
}
