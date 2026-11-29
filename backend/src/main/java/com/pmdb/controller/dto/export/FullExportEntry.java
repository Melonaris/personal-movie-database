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

/** An entry in the full-mode export: like {@link ExportEntry} plus {@code hidden}, with all labels and their flags. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullExportEntry(UUID id, EntryType type, EntryStatus status, String title, boolean hidden,
		String originalTitle, LocalDate releaseDate, String description, String posterPath, Integer tmdbId,
		Integer runtimeMinutes, SeriesStatus seriesStatus, String trailer, UUID composer,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<UUID> directors,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<UUID> creators, Instant createdAt,
		List<FullExportLabel> tags, List<FullExportLabel> genres, List<FullExportCompany> studios,
		List<FullExportCompany> networks, Set<String> unknownFields,
		List<SeasonDto> seasons, List<ExportWatchEvent> watchEvents, List<ExportWatchthrough> watchthroughs,
		List<ExportRole> cast,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<ExportShort> shorts) implements ExportEntryView {
}
