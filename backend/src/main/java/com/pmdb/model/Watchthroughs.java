package com.pmdb.model;

import java.util.List;

/** The watchthroughs of one series (newest first) and its seasons, which the progress is checked against. */
public record Watchthroughs(List<WatchthroughInfo> items, List<SeasonInfo> seasons) {
}
