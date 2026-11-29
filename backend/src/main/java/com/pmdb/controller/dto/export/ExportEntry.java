package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * An entry in the normal-mode export: no {@code hidden} property at all, and only the labels the session may see.
 * {@code studios} / {@code networks} (step 21, file version 6) like {@code genres}, with their TMDB ids. Empty fields
 * are left out; {@code unknownFields} are the field keys that were marked deliberately unknown. {@code id} (step 23.6,
 * file version 7): the entry's id, which the file's rounds name. {@code shorts} (step 30, file version 10): the entry's
 * shorts in order, left out when it has none.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportEntry(UUID id, EntryType type, EntryStatus status, String title, String originalTitle,
		LocalDate releaseDate, String description, String posterPath, Integer tmdbId, Integer runtimeMinutes,
		SeriesStatus seriesStatus, String trailer, UUID composer,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<UUID> directors,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<UUID> creators, Instant createdAt, List<ExportLabel> tags,
		List<ExportLabel> genres, List<ExportCompany> studios, List<ExportCompany> networks,
		Set<String> unknownFields, List<SeasonDto> seasons,
		List<ExportWatchEvent> watchEvents, List<ExportWatchthrough> watchthroughs, List<ExportRole> cast,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<ExportShort> shorts)
		implements ExportEntryView {
}
