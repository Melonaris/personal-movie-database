package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.controller.dto.export.ExportResponse;
import com.pmdb.controller.dto.export.ImportCollection;
import com.pmdb.controller.dto.export.ImportCompany;
import com.pmdb.controller.dto.export.ImportEntry;
import com.pmdb.controller.dto.export.ImportLabel;
import com.pmdb.controller.dto.export.ImportPerson;
import com.pmdb.controller.dto.export.ImportPreviewResponse;
import com.pmdb.controller.dto.export.ImportRequest;
import com.pmdb.controller.dto.export.ImportRound;
import com.pmdb.controller.dto.export.ImportWatchEvent;
import com.pmdb.controller.dto.export.ImportWatchthrough;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryInput;
import com.pmdb.model.ImportFile;
import com.pmdb.model.ImportedCollection;
import com.pmdb.model.ImportedComposer;
import com.pmdb.model.ImportedFilmmaker;
import com.pmdb.model.ImportPreview;
import com.pmdb.model.ImportedEntry;
import com.pmdb.model.ImportedPerson;
import com.pmdb.model.ImportedRound;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
 * <p>
 * A field removed by a later migration is ignored in an older file: its property like any unknown one, and its key in
 * {@code unknownFields} is dropped ({@link #REMOVED_FIELDS}), so an older export still imports.
 */
@Mapper
public abstract class ImportMapper {

	/** Field keys of removed fields an older file may still name in {@code unknownFields} (V10: the manual rating). */
	static final Set<String> REMOVED_FIELDS = Set.of("rating");

	@Autowired
	protected EntryMapper entryMapper;

	/**
	 * The file's actors and entries, in order (their positions are what the errors, the preview's duplicates and
	 * {@code skip} refer to). An actor's {@code hidden} is only read for a full session; every malformed one of the
	 * file is reported together, keyed by its position (e.g. {@code people[1].hidden}, {@code entries[0].tags[0].hidden},
	 * step 28: {@code collections[2].hidden}).
	 */
	public ImportFile toImported(SessionContext ctx, ImportRequest request) {
		checkVersion(request);
		boolean full = ctx.fullAccess();
		Map<String, String> errors = new LinkedHashMap<>();
		List<ImportedPerson> people = new ArrayList<>();
		List<ImportPerson> filePeople = request.people() == null ? List.of() : request.people();
		for (int i = 0; i < filePeople.size(); i++) {
			ImportPerson p = filePeople.get(i);
			people.add(new ImportedPerson(p.id(), p.tmdbPersonId(), p.name(), p.pictureUrl(), p.tmdbProfilePath(),
					Boolean.TRUE.equals(p.pictureUnknown()), full && Boolean.TRUE.equals(hiddenAt("people[" + i + "]", p.hidden(), errors))));
		}
		List<ImportedEntry> entries = new ArrayList<>();
		for (int i = 0; i < request.entries().size(); i++) {
			entries.add(toImported(ctx, "entries[" + i + "]", request.entries().get(i), errors));
		}
		List<ImportedComposer> composers = request.composers() == null ? List.of()
				: request.composers()
					.stream()
					.map(c -> c == null ? null : new ImportedComposer(c.id(), c.name(), c.tmdbPersonId()))
					.toList();
		List<ImportedFilmmaker> filmmakers = request.filmmakers() == null ? List.of()
				: request.filmmakers()
					.stream()
					.map(f -> f == null ? null : new ImportedFilmmaker(f.id(), f.name(), f.tmdbPersonId()))
					.toList();
		// step 23.6: the rounds as they are (the service checks them); none in an older file
		List<ImportedRound> rounds = request.rounds() == null ? List.of()
				: request.rounds().stream().map(ImportMapper::toRound).toList();
		// step 28: the collections, hidden only for a full session (a malformed flag keyed collections[i].hidden)
		List<ImportedCollection> collections = new ArrayList<>();
		List<ImportCollection> fileCollections = request.collections() == null ? List.of() : request.collections();
		for (int i = 0; i < fileCollections.size(); i++) {
			ImportCollection c = fileCollections.get(i);
			collections.add(c == null ? null
					: new ImportedCollection(c.id(), c.name(), c.description(),
							full && Boolean.TRUE.equals(hiddenAt("collections[" + i + "]", c.hidden(), errors)),
							c.parents(), c.entries()));
		}
		throwIfAny(errors);
		return new ImportFile(people, composers, filmmakers, entries, rounds, collections);
	}

	/** The preview in the session's shape: the duplicates carry no {@code hidden} property in normal mode. */
	public ImportPreviewResponse toResponse(SessionContext ctx, ImportPreview preview) {
		return new ImportPreviewResponse(preview.entries(), preview.movies(), preview.series(), preview.watchEvents(),
				preview.watchthroughs(), preview.collections(),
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

	/** One entry of the file, at {@code index} of its {@code entries}. */
	public ImportedEntry toImported(SessionContext ctx, int index, ImportEntry e) {
		Map<String, String> errors = new LinkedHashMap<>();
		ImportedEntry imported = toImported(ctx, "entries[" + index + "]", e, errors);
		throwIfAny(errors);
		return imported;
	}

	private ImportedEntry toImported(SessionContext ctx, String position, ImportEntry e, Map<String, String> errors) {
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
		addIfGiven(present, "trailer", e.trailer());
		// step 20: a list the file gives puts its field into present, so a series' directors are "does not apply"
		if (e.directors() != null && !e.directors().isEmpty()) {
			present.add("director");
		}
		if (e.creators() != null && !e.creators().isEmpty()) {
			present.add("creator");
		}
		// step 21: likewise, so a movie's networks are "does not apply"
		if (e.studios() != null && !e.studios().isEmpty()) {
			present.add("studio");
		}
		if (e.networks() != null && !e.networks().isEmpty()) {
			present.add("network");
		}
		List<SeasonInfo> seasons = e.seasons() == null ? List.of() : e.seasons().stream().map(this::toSeason).toList();
		if (!seasons.isEmpty()) {
			present.add(EntryInput.SEASONS);
		}
		EntryInput input = new EntryInput(e.type(), e.status(), e.title(), e.originalTitle(), e.releaseDate(),
				e.description(), e.posterPath(), e.tmdbId(), e.runtimeMinutes(), e.seriesStatus(), e.trailer(), null, null,
				null, null, null, null, null, null, null, null, null, null, null, seasons, null, null, null, withoutRemovedFields(e.unknownFields()), full ? hiddenAt(position, e.hidden(), errors) : null, present);
		return new ImportedEntry(e.id(), input, e.createdAt(), labels(full, position + ".tags", e.tags(), errors),
				labels(full, position + ".genres", e.genres(), errors),
				companies(full, position + ".studios", e.studios(), errors),
				companies(full, position + ".networks", e.networks(), errors),
				e.watchEvents() == null ? List.of() : e.watchEvents().stream().map(this::toWatchEvent).toList(),
				e.watchthroughs() == null ? List.of() : e.watchthroughs().stream().map(this::toWatchthrough).toList(),
				e.cast() == null ? List.of()
						: e.cast()
							.stream()
							.map(r -> new ImportedEntry.Role(r.person(), r.character(), Boolean.TRUE.equals(r.voice()),
									r.order(), r.episodeCount()))
							.toList(),
				e.composer(), e.directors(), e.creators(),
				e.shorts() == null ? List.of()
						: e.shorts().stream().map(s -> new ImportedEntry.Short(s.video(), s.title())).toList());
	}

	private static ImportedRound toRound(ImportRound round) {
		if (round == null) {
			return null;
		}
		return new ImportedRound(round.id(), round.submittedAt(), round.places() == null ? null
				: round.places()
					.stream()
					.map(p -> p == null ? null : new ImportedRound.Place(p.entry(), p.place()))
					.toList());
	}

	private static Set<String> withoutRemovedFields(Set<String> unknownFields) {
		if (unknownFields == null) {
			return null;
		}
		Set<String> kept = new LinkedHashSet<>(unknownFields);
		kept.removeAll(REMOVED_FIELDS);
		return kept;
	}

	private static void addIfGiven(Set<String> present, String key, Object value) {
		if (value != null) {
			present.add(key);
		}
	}

	private static List<ImportedEntry.Label> labels(boolean full, String position, List<ImportLabel> labels,
			Map<String, String> errors) {
		List<ImportedEntry.Label> result = new ArrayList<>();
		for (int i = 0; labels != null && i < labels.size(); i++) {
			ImportLabel l = labels.get(i);
			result.add(new ImportedEntry.Label(l.name(), l.tmdbGenreId(),
					full && Boolean.TRUE.equals(hiddenAt(position + "[" + i + "]", l.hidden(), errors))));
		}
		return result;
	}

	private static List<ImportedEntry.Company> companies(boolean full, String position, List<ImportCompany> list,
			Map<String, String> errors) {
		List<ImportedEntry.Company> result = new ArrayList<>();
		for (int i = 0; list != null && i < list.size(); i++) {
			ImportCompany c = list.get(i);
			result.add(new ImportedEntry.Company(c.name(), c.tmdbId(),
					full && Boolean.TRUE.equals(hiddenAt(position + "[" + i + "]", c.hidden(), errors))));
		}
		return result;
	}

	/**
	 * {@link HiddenFlag#parse} for the value at {@code position} of the file: a malformed one is collected keyed
	 * {@code position + ".hidden"} (with the same message) instead of the bare {@code hidden}. Only called for a full
	 * session.
	 */
	private static Boolean hiddenAt(String position, Object raw, Map<String, String> errors) {
		try {
			return HiddenFlag.parse(raw);
		}
		catch (FieldValidationException ex) {
			ex.errors().values().forEach(message -> errors.put(position + ".hidden", message));
			return null;
		}
	}

	private static void throwIfAny(Map<String, String> errors) {
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
	}

	abstract SeasonInfo toSeason(SeasonDto season);

	abstract ImportedEntry.WatchEvent toWatchEvent(ImportWatchEvent event);

	abstract ImportedEntry.Watchthrough toWatchthrough(ImportWatchthrough watchthrough);

}
