package com.pmdb.model;

import com.pmdb.model.enums.WatchthroughStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * One entry of an import file, as the import service takes it. {@code input} carries the column values, the unknown
 * markers, the seasons and (for a full session only) {@code hidden}; its {@code present} set names the keys the file
 * had a value for. Tags and genres are kept apart from it, because the file may name their {@code hidden} flag and TMDB
 * genre id, which an {@link EntryInput} can't carry.
 */
public record ImportedEntry(EntryInput input, Instant createdAt, List<Label> tags, List<Label> genres,
		List<WatchEvent> watchEvents, List<Watchthrough> watchthroughs) {

	public ImportedEntry {
		tags = tags == null ? List.of() : List.copyOf(tags);
		genres = genres == null ? List.of() : List.copyOf(genres);
		watchEvents = watchEvents == null ? List.of() : List.copyOf(watchEvents);
		watchthroughs = watchthroughs == null ? List.of() : List.copyOf(watchthroughs);
	}

	/** A tag or genre of the file. {@code hidden} is only ever true for a full session (the mapper sees to that). */
	public record Label(String name, Integer tmdbGenreId, boolean hidden) {
	}

	public record WatchEvent(LocalDate watchedOn, String note) {
	}

	public record Watchthrough(LocalDate startedOn, LocalDate finishedOn, WatchthroughStatus status,
			Integer currentSeason, Integer currentEpisode) {
	}

}
