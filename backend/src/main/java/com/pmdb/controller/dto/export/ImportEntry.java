package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * One entry of an import file, the shape {@link ExportEntry} / {@link FullExportEntry} write. Everything but the type
 * and the title is optional; the value rules are checked by the import service with the field rules of a create.
 * {@code hidden} (of the entry, and of a label) is kept as the raw JSON value and only interpreted for a full session,
 * like in the entry request: in normal mode any value, even a malformed one, is ignored like an unknown property.
 * {@code directors} / {@code creators} (step 20, file version 5) are ids of the file's {@code filmmakers}, in order.
 * {@code studios} / {@code networks} (step 21, file version 6) are labels like {@code genres}, with their TMDB ids.
 * {@code id} (step 23.6, file version 7) is any text, unique among the file's entries, that the file's rounds name;
 * optional (older files have none). {@code shorts} (step 30, file version 10): the entry's shorts in order.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportEntry(String id, EntryType type, EntryStatus status, String title, String originalTitle,
		LocalDate releaseDate, String description, String posterPath, Integer tmdbId, Integer runtimeMinutes,
		SeriesStatus seriesStatus, String trailer, String composer, List<String> directors,
		List<String> creators, Instant createdAt, Object hidden,
		List<@NotNull(message = "must not be null") @Valid ImportLabel> tags, List<@NotNull(message = "must not be null") @Valid ImportLabel> genres,
		List<@NotNull(message = "must not be null") @Valid ImportCompany> studios,
		List<@NotNull(message = "must not be null") @Valid ImportCompany> networks, Set<@NotBlank(message = "must only contain field keys") String> unknownFields,
		List<@NotNull(message = "must not be null") @Valid SeasonDto> seasons, List<@NotNull(message = "must not be null") @Valid ImportWatchEvent> watchEvents,
		List<@NotNull(message = "must not be null") @Valid ImportWatchthrough> watchthroughs,
		List<@NotNull(message = "must not be null") ImportRole> cast,
		List<@NotNull(message = "must not be null") ImportShort> shorts) {
}
