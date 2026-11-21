package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.controller.dto.export.ExportResponse;
import com.pmdb.controller.dto.export.ImportEntry;
import com.pmdb.controller.dto.export.ImportLabel;
import com.pmdb.controller.dto.export.ImportPreviewResponse;
import com.pmdb.controller.dto.export.ImportRequest;
import com.pmdb.controller.dto.export.ImportWatchEvent;
import com.pmdb.controller.dto.export.ImportWatchthrough;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryInput;
import com.pmdb.model.ImportFile;
import com.pmdb.model.ImportPreview;
import com.pmdb.model.ImportedEntry;
import com.pmdb.model.ImportedPerson;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.mapstruct.Mapper;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * An import file → the service input. {@code hidden} (of an entry or a label) is only read for a full session; for a
 * normal session it is dropped whatever it is, like any unknown property, so even a malformed value is no 400 that
 * would reveal the property. The service ignores it for normal sessions too.
 * <p>
 * Which values the file gave is recorded in the input's {@code present} set (a value that is absent or null leaves the
 * field MISSING), so the field rules treat a key the file didn't give like one a create request didn't mention.
 */
@Mapper
public abstract class ImportMapper {

	@Autowired
	protected EntryMapper entryMapper;

	/**
	 * The file's actors and entries, in order (their positions are what the errors, the preview's duplicates and
	 * {@code skip} refer to). An actor's {@code hidden} is only read for a full session.
	 */
	public ImportFile toImported(SessionContext ctx, ImportRequest request) {
		checkVersion(request);
		boolean full = ctx.fullAccess();
		List<ImportedPerson> people = request.people() == null ? List.of()
				: request.people()
					.stream()
					.map(p -> new ImportedPerson(p.id(), p.tmdbPersonId(), p.name(), p.pictureUrl(), p.tmdbProfilePath(),
							full && Boolean.TRUE.equals(HiddenFlag.parse(p.hidden()))))
					.toList();
		return new ImportFile(people, request.entries().stream().map(e -> toImported(ctx, e)).toList());
	}

	/** The preview in the session's shape: the duplicates carry no {@code hidden} property in normal mode. */
	public ImportPreviewResponse toResponse(SessionContext ctx, ImportPreview preview) {
		return new ImportPreviewResponse(preview.entries(), preview.movies(), preview.series(), preview.watchEvents(),
				preview.watchthroughs(),
				preview.duplicates()
					.stream()
					.map(d -> new ImportPreviewResponse.Duplicate(d.index(), d.title(),
							entryMapper.toSimilar(ctx, d.matches())))
					.toList());
	}

	/** The positions to skip (none when absent). */
	public Set<Integer> skipped(ImportRequest request) {
		return request.skip() == null ? Set.of() : new LinkedHashSet<>(request.skip());
	}

	private static void checkVersion(ImportRequest request) {
		if (request.version() != null && !ExportResponse.READABLE_VERSIONS.contains(request.version())) {
			throw new FieldValidationException("version", "is not a supported export version");
		}
	}

	public ImportedEntry toImported(SessionContext ctx, ImportEntry e) {
		boolean full = ctx.fullAccess();
		Set<String> present = new LinkedHashSet<>();
		addIfGiven(present, "type", e.type());
		addIfGiven(present, "status", e.status());
		addIfGiven(present, "title", e.title());
		addIfGiven(present, "originalTitle", e.originalTitle());
		addIfGiven(present, "releaseDate", e.releaseDate());
		addIfGiven(present, "description", e.description());
		addIfGiven(present, "posterPath", e.posterPath());
		addIfGiven(present, "tmdbId", e.tmdbId());
		addIfGiven(present, "runtimeMinutes", e.runtimeMinutes());
		addIfGiven(present, "seriesStatus", e.seriesStatus());
		addIfGiven(present, "rating", e.rating());
		List<SeasonInfo> seasons = e.seasons() == null ? List.of() : e.seasons().stream().map(this::toSeason).toList();
		if (!seasons.isEmpty()) {
			present.add(EntryInput.SEASONS);
		}
		EntryInput input = new EntryInput(e.type(), e.status(), e.title(), e.originalTitle(), e.releaseDate(),
				e.description(), e.posterPath(), e.tmdbId(), e.runtimeMinutes(), e.seriesStatus(), e.rating(), null,
				null, null, seasons, null, e.unknownFields(), full ? HiddenFlag.parse(e.hidden()) : null, present);
		return new ImportedEntry(input, e.createdAt(), labels(full, e.tags()), labels(full, e.genres()),
				e.watchEvents() == null ? List.of() : e.watchEvents().stream().map(this::toWatchEvent).toList(),
				e.watchthroughs() == null ? List.of() : e.watchthroughs().stream().map(this::toWatchthrough).toList(),
				e.cast() == null ? List.of()
						: e.cast()
							.stream()
							.map(r -> new ImportedEntry.Role(r.person(), r.character(), Boolean.TRUE.equals(r.voice()),
									r.order(), r.episodeCount(), r.tmdbRoleKey()))
							.toList());
	}

	private static void addIfGiven(Set<String> present, String key, Object value) {
		if (value != null) {
			present.add(key);
		}
	}

	private static List<ImportedEntry.Label> labels(boolean full, List<ImportLabel> labels) {
		return labels == null ? List.of()
				: labels.stream()
					.map(l -> new ImportedEntry.Label(l.name(), l.tmdbGenreId(),
							full && Boolean.TRUE.equals(HiddenFlag.parse(l.hidden()))))
					.toList();
	}

	abstract SeasonInfo toSeason(SeasonDto season);

	abstract ImportedEntry.WatchEvent toWatchEvent(ImportWatchEvent event);

	abstract ImportedEntry.Watchthrough toWatchthrough(ImportWatchthrough watchthrough);

}
