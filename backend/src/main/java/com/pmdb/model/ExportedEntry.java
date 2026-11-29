package com.pmdb.model;

import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EntryShort;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Network;
import com.pmdb.model.entity.Studio;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.TreeSet;

/**
 * An entry with everything the export carries, already filtered for the session: {@code tags} and {@code genres} are
 * the labels the session may see (normal mode: no hidden ones), {@code unknownFields} the keys marked unknown (sorted, so
 * two exports of the same data are identical; read inside the transaction), and the watch data and seasons were read through the
 * entry's visibility. {@code cast} (step 13) are the entry's roles the session may see (normal mode: never a hidden
 * actor's), with their actors loaded. {@code composer} (step 15) is the id of the entry's composer (a reference to the
 * file's {@code composers}), or null. {@code directors} / {@code creators} (step 20) are the ids of the entry's lists in
 * order (references to the file's {@code filmmakers}), read inside the transaction. {@code studios} / {@code networks}
 * (step 21) are the ones the session may see, like the genres. {@code shorts} (step 30) are the entry's shorts in
 * their order.
 */
public record ExportedEntry(Entry entry, Set<String> unknownFields, List<Tag> tags, List<Genre> genres,
		List<Studio> studios, List<Network> networks, List<SeasonInfo> seasons,
		List<WatchEvent> watchEvents, List<Watchthrough> watchthroughs, List<CastRole> cast, UUID composer,
		List<UUID> directors, List<UUID> creators, List<EntryShort> shorts) {

	public ExportedEntry {
		directors = List.copyOf(directors);
		creators = List.copyOf(creators);
		shorts = List.copyOf(shorts);
		cast = List.copyOf(cast);
		unknownFields = Collections.unmodifiableSet(new TreeSet<>(unknownFields));
		tags = List.copyOf(tags);
		genres = List.copyOf(genres);
		studios = List.copyOf(studios);
		networks = List.copyOf(networks);
		seasons = List.copyOf(seasons);
		watchEvents = List.copyOf(watchEvents);
		watchthroughs = List.copyOf(watchthroughs);
	}

}
