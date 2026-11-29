package com.pmdb.model;

import com.pmdb.model.enums.WatchthroughStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * One entry of an import file, as the import service takes it. {@code input} carries the column values, the unknown
 * markers, the seasons and (for a full session only) {@code hidden}; its {@code present} set names the keys the file
 * had a value for. Tags and genres are kept apart from it, because the file may name their {@code hidden} flag and TMDB
 * genre id, which an {@link EntryInput} can't carry. {@code cast} (file version 2, step 13): the entry's roles, each
 * naming an actor of the file by its id there. {@code composer} (file version 3, step 15): the id of a composer of the
 * file, or null. {@code directors} / {@code creators} (file version 5, step 20): ids of the file's filmmakers, in order
 * (may contain nulls, which the import service reports). {@code studios} / {@code networks} (file version 6, step 21):
 * labels like the genres, kept apart for the same reason. {@code id} (file version 7, step 23.6): the entry's id in the
 * file, which the file's rounds name; optional (older files have none), never the id of the created entry.
 * {@code shorts} (file version 10, step 30): the entry's shorts in order, as the file has them (checked by the import
 * service).
 */
public record ImportedEntry(String id, EntryInput input, Instant createdAt, List<Label> tags, List<Label> genres,
		List<Company> studios, List<Company> networks, List<WatchEvent> watchEvents, List<Watchthrough> watchthroughs, List<Role> cast, String composer,
		List<String> directors, List<String> creators, List<Short> shorts) {

	public ImportedEntry {
		directors = NullableLists.copyOrEmpty(directors);
		creators = NullableLists.copyOrEmpty(creators);
		shorts = NullableLists.copyOrEmpty(shorts);
		cast = cast == null ? List.of() : List.copyOf(cast);
		tags = tags == null ? List.of() : List.copyOf(tags);
		genres = genres == null ? List.of() : List.copyOf(genres);
		studios = studios == null ? List.of() : List.copyOf(studios);
		networks = networks == null ? List.of() : List.copyOf(networks);
		watchEvents = watchEvents == null ? List.of() : List.copyOf(watchEvents);
		watchthroughs = watchthroughs == null ? List.of() : List.copyOf(watchthroughs);
	}

	/** A tag or genre of the file. {@code hidden} is only ever true for a full session (the mapper sees to that). */
	public record Label(String name, Integer tmdbGenreId, boolean hidden) {
	}

	/**
	 * A studio or network of the file (step 21, file version 6). {@code hidden} is only ever true for a full session.
	 */
	public record Company(String name, Integer tmdbId, boolean hidden) {
	}

	public record WatchEvent(LocalDate watchedOn, String note) {
	}

	/** A role of the file: {@code person} is the id of an actor of the file. */
	public record Role(String person, String character, boolean voice, Integer order, Integer episodeCount) {
	}

	/** A short of the file (step 30): {@code video} as the file has it (a stored key or a link), its title or null. */
	public record Short(String video, String title) {
	}

	public record Watchthrough(LocalDate startedOn, LocalDate finishedOn, WatchthroughStatus status,
			Integer currentSeason, Integer currentEpisode) {
	}

}
