package com.pmdb.controller.dto.watch;

import com.pmdb.controller.dto.entry.SeasonDto;
import java.util.List;

/** The watchthroughs of a series, newest first, and its seasons (for the progress inputs). */
public record WatchthroughsResponse(List<WatchthroughResponse> items, List<SeasonDto> seasons) {
}
