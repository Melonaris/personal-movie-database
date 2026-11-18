package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.controller.dto.export.ExportEntry;
import com.pmdb.controller.dto.export.ExportEntryView;
import com.pmdb.controller.dto.export.ExportLabel;
import com.pmdb.controller.dto.export.ExportResponse;
import com.pmdb.controller.dto.export.ExportWatchEvent;
import com.pmdb.controller.dto.export.ExportWatchthrough;
import com.pmdb.controller.dto.export.FullExportEntry;
import com.pmdb.controller.dto.export.FullExportLabel;
import com.pmdb.model.ExportedEntry;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Label;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import java.time.Instant;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Exported entries → the export file. The shape is chosen by mode: {@link FullExportEntry} (with {@code hidden}, and
 * label flags) for full sessions, {@link ExportEntry} (no such property at all) for normal ones. The labels come
 * already filtered for the session ({@link ExportedEntry}); the entity's own tag and genre sets are never read here.
 * The explicit mappings of {@code tags}, {@code genres} and {@code unknownFields} matter: without them the spread of
 * the entry ({@code target = "."}) would read the entity's own, unfiltered sets (and outside the transaction).
 */
@Mapper
public interface ExportMapper {

	default ExportResponse toResponse(SessionContext ctx, List<ExportedEntry> entries, Instant exportedAt) {
		return new ExportResponse(ExportResponse.VERSION, exportedAt,
				entries.stream().map(e -> toView(ctx, e)).toList());
	}

	default ExportEntryView toView(SessionContext ctx, ExportedEntry entry) {
		return ctx.fullAccess() ? toFull(entry) : toNormal(entry);
	}

	@Mapping(target = ".", source = "entry")
	@Mapping(target = "unknownFields", source = "unknownFields")
	@Mapping(target = "tags", source = "tags")
	@Mapping(target = "genres", source = "genres")
	ExportEntry toNormal(ExportedEntry entry);

	@Mapping(target = ".", source = "entry")
	@Mapping(target = "unknownFields", source = "unknownFields")
	@Mapping(target = "tags", source = "tags")
	@Mapping(target = "genres", source = "genres")
	FullExportEntry toFull(ExportedEntry entry);

	default ExportLabel toLabel(Label label) {
		return new ExportLabel(label.getName(), tmdbGenreId(label));
	}

	default FullExportLabel toFullLabel(Label label) {
		return new FullExportLabel(label.getName(), tmdbGenreId(label), label.isHidden());
	}

	private static Integer tmdbGenreId(Label label) {
		return label instanceof Genre g ? g.getTmdbGenreId() : null;
	}

	SeasonDto toSeason(SeasonInfo season);

	ExportWatchEvent toWatchEvent(WatchEvent event);

	ExportWatchthrough toWatchthrough(Watchthrough watchthrough);

}
