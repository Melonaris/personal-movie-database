package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.controller.dto.export.ExportCollection;
import com.pmdb.controller.dto.export.ExportCollectionView;
import com.pmdb.controller.dto.export.ExportCompany;
import com.pmdb.controller.dto.export.ExportComposer;
import com.pmdb.controller.dto.export.ExportFilmmaker;
import com.pmdb.controller.dto.export.ExportEntry;
import com.pmdb.controller.dto.export.ExportEntryView;
import com.pmdb.controller.dto.export.ExportLabel;
import com.pmdb.controller.dto.export.ExportPerson;
import com.pmdb.controller.dto.export.ExportPersonView;
import com.pmdb.controller.dto.export.ExportResponse;
import com.pmdb.controller.dto.export.ExportRole;
import com.pmdb.controller.dto.export.ExportRound;
import com.pmdb.controller.dto.export.ExportShort;
import com.pmdb.controller.dto.export.ExportWatchEvent;
import com.pmdb.controller.dto.export.ExportWatchthrough;
import com.pmdb.controller.dto.export.FullExportCollection;
import com.pmdb.controller.dto.export.FullExportCompany;
import com.pmdb.controller.dto.export.FullExportEntry;
import com.pmdb.controller.dto.export.FullExportLabel;
import com.pmdb.controller.dto.export.FullExportPerson;
import com.pmdb.model.ExportedCollection;
import com.pmdb.model.ExportedData;
import com.pmdb.model.ExportedEntry;
import com.pmdb.model.ExportedRound;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.CompanyLabel;
import com.pmdb.model.entity.Composer;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.model.entity.EntryShort;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Label;
import com.pmdb.model.entity.Person;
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
 * The explicit mappings of {@code tags}, {@code genres}, {@code studios}, {@code networks} and {@code unknownFields}
 * matter: without them the spread of
 * the entry ({@code target = "."}) would read the entity's own, unfiltered sets (and outside the transaction).
 */
@Mapper
public interface ExportMapper {

	default ExportResponse toResponse(SessionContext ctx, ExportedData data, Instant exportedAt) {
		return new ExportResponse(ExportResponse.VERSION, exportedAt,
				data.people().stream().map(p -> toPersonView(ctx, p)).toList(), toComposers(data.composers()),
				toFilmmakers(data.filmmakers()),
				data.entries().stream().map(e -> toView(ctx, e)).toList(),
				data.rounds().stream().map(ExportMapper::toRound).toList(),
				data.collections().stream().map(c -> toCollectionView(ctx, c)).toList());
	}

	/**
	 * Step 28: a collection in the session's shape (normal mode: no {@code hidden} property); its parents and entries by
	 * their ids, which are their ids in the file.
	 */
	default ExportCollectionView toCollectionView(SessionContext ctx, ExportedCollection exported) {
		EntryCollection c = exported.collection();
		return ctx.fullAccess()
				? new FullExportCollection(c.getId(), c.getName(), c.getDescription(), c.isHidden(), exported.parentIds(),
						exported.entryIds())
				: new ExportCollection(c.getId(), c.getName(), c.getDescription(), exported.parentIds(),
						exported.entryIds());
	}

	/** Step 23.6: a whole round; its places name the entries by their id, which is their {@code id} in the file. */
	private static ExportRound toRound(ExportedRound round) {
		return new ExportRound(round.id(), round.submittedAt(),
				round.places().stream().map(p -> new ExportRound.Place(p.entryId(), p.place())).toList());
	}

	/** An actor in the session's shape (normal mode: no {@code hidden} property). */
	default ExportPersonView toPersonView(SessionContext ctx, Person person) {
		return ctx.fullAccess() ? toFullPerson(person) : toPerson(person);
	}

	ExportPerson toPerson(Person person);

	/** Step 15: one shape for both modes (composers have no hidden flag). */
	List<ExportComposer> toComposers(List<Composer> composers);

	/** Step 20: one shape for both modes (filmmakers have no hidden flag). */
	List<ExportFilmmaker> toFilmmakers(List<Filmmaker> filmmakers);

	FullExportPerson toFullPerson(Person person);

	/** A role; {@code person} is the actor's id, a reference to the file's {@code people}. */
	default ExportRole toRole(CastRole role) {
		return new ExportRole(role.getPerson().getId(), role.getCharacterName(), role.isVoice(), role.getBillingOrder(),
				role.getEpisodeCount());
	}

	default ExportEntryView toView(SessionContext ctx, ExportedEntry entry) {
		return ctx.fullAccess() ? toFull(entry) : toNormal(entry);
	}

	@Mapping(target = ".", source = "entry")
	@Mapping(target = "unknownFields", source = "unknownFields")
	@Mapping(target = "tags", source = "tags")
	@Mapping(target = "genres", source = "genres")
	@Mapping(target = "studios", source = "studios")
	@Mapping(target = "networks", source = "networks")
	@Mapping(target = "cast", source = "cast")
	@Mapping(target = "composer", source = "composer")
	@Mapping(target = "directors", source = "directors")
	@Mapping(target = "creators", source = "creators")
	@Mapping(target = "shorts", source = "shorts")
	ExportEntry toNormal(ExportedEntry entry);

	@Mapping(target = ".", source = "entry")
	@Mapping(target = "unknownFields", source = "unknownFields")
	@Mapping(target = "tags", source = "tags")
	@Mapping(target = "genres", source = "genres")
	@Mapping(target = "studios", source = "studios")
	@Mapping(target = "networks", source = "networks")
	@Mapping(target = "cast", source = "cast")
	@Mapping(target = "composer", source = "composer")
	@Mapping(target = "directors", source = "directors")
	@Mapping(target = "creators", source = "creators")
	@Mapping(target = "shorts", source = "shorts")
	FullExportEntry toFull(ExportedEntry entry);

	default ExportLabel toLabel(Label label) {
		return new ExportLabel(label.getName(), tmdbGenreId(label));
	}

	default FullExportLabel toFullLabel(Label label) {
		return new FullExportLabel(label.getName(), tmdbGenreId(label), label.isHidden());
	}

	/** Step 21: a studio or network. */
	default ExportCompany toCompany(CompanyLabel label) {
		return new ExportCompany(label.getName(), label.getTmdbId());
	}

	default FullExportCompany toFullCompany(CompanyLabel label) {
		return new FullExportCompany(label.getName(), label.getTmdbId(), label.isHidden());
	}

	private static Integer tmdbGenreId(Label label) {
		return label instanceof Genre g ? g.getTmdbGenreId() : null;
	}

	SeasonDto toSeason(SeasonInfo season);

	ExportWatchEvent toWatchEvent(WatchEvent event);

	/** Step 30: a short, its stored key and title. */
	default ExportShort toShort(EntryShort entryShort) {
		return new ExportShort(entryShort.getVideoKey(), entryShort.getTitle());
	}

	ExportWatchthrough toWatchthrough(Watchthrough watchthrough);

}
