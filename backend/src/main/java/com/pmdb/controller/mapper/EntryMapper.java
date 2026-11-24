package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.PageResponse;
import com.pmdb.controller.dto.cast.CastPickRequest;
import com.pmdb.controller.dto.entry.EntryRequest;
import com.pmdb.controller.dto.entry.EntryResponse;
import com.pmdb.controller.dto.entry.EntryView;
import com.pmdb.controller.dto.entry.FullEntryResponse;
import com.pmdb.controller.dto.entry.FullSimilarEntryResponse;
import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.controller.dto.entry.SimilarEntryResponse;
import com.pmdb.controller.dto.entry.SimilarEntryView;
import com.pmdb.model.CastPick;
import com.pmdb.model.EntryInput;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.SimilarEntry;
import java.time.LocalDate;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.data.domain.Page;

/**
 * Entries → response DTOs, and the request DTO → the service input.
 * <p>
 * The response type is chosen by mode: {@link FullEntryResponse} (with {@code hidden}) for full sessions,
 * {@link EntryResponse} (no such property at all) for normal ones. They are separate types, not one type with a
 * nullable property. The labels come already filtered for the session ({@link EntryWithStates}); the entity's own
 * label sets are never read here.
 */
@Mapper(uses = LabelMapper.class)
public interface EntryMapper {

	default EntryView toView(SessionContext ctx, EntryWithStates entry) {
		return ctx.fullAccess() ? toFull(entry) : toNormal(entry);
	}

	default PageResponse<EntryView> toPage(SessionContext ctx, Page<EntryWithStates> page) {
		return new PageResponse<>(page.getContent().stream().map(e -> toView(ctx, e)).toList(),
				page.getTotalElements(), page.getNumber(), page.getSize());
	}

	@Mapping(target = ".", source = "entry")
	@Mapping(target = ".", source = "computed")
	@Mapping(target = "tags", source = "tags")
	@Mapping(target = "genres", source = "genres")
	@Mapping(target = "studios", source = "studios")
	@Mapping(target = "networks", source = "networks")
	@Mapping(target = "composer", source = "composer")
	@Mapping(target = "directors", source = "directors")
	@Mapping(target = "creators", source = "creators")
	EntryResponse toNormal(EntryWithStates entry);

	@Mapping(target = ".", source = "entry")
	@Mapping(target = ".", source = "computed")
	@Mapping(target = "tags", source = "tags")
	@Mapping(target = "genres", source = "genres")
	@Mapping(target = "studios", source = "studios")
	@Mapping(target = "networks", source = "networks")
	@Mapping(target = "composer", source = "composer")
	@Mapping(target = "directors", source = "directors")
	@Mapping(target = "creators", source = "creators")
	FullEntryResponse toFull(EntryWithStates entry);

	/**
	 * The service input of a create or update. {@code hidden} is only read for a full session; a normal session's
	 * value is dropped whatever it is (the services ignore it for normal sessions too).
	 */
	default EntryInput toInput(SessionContext ctx, EntryRequest request) {
		return toInput(request, ctx.fullAccess() ? HiddenFlag.parse(request.getHidden()) : null);
	}

	/**
	 * The list's {@code hidden} filter. It only exists in full mode, so a normal session's value is ignored whatever
	 * it is, exactly like an unknown parameter. In full mode: absent = no filter, {@code true} / {@code false}, anything
	 * else is a 400 {@code hidden}.
	 */
	default Boolean hiddenFilterOf(SessionContext ctx, String raw) {
		return ctx.fullAccess() ? HiddenFlag.parseParameter(raw) : null;
	}

	@Mapping(target = "present", source = "request.presentFields")
	@Mapping(target = "hidden", source = "hiddenFlag")
	EntryInput toInput(EntryRequest request, Boolean hiddenFlag);

	/** One {@code addCast} item; an absent {@code voice} is false. */
	default CastPick toPick(CastPickRequest pick) {
		return new CastPick(pick.tmdbPersonId(), pick.tmdbCharacter(), pick.character(),
				Boolean.TRUE.equals(pick.voice()));
	}

	SeasonInfo toSeason(SeasonDto season);

	/** Duplicate-check results in the session's shape (normal mode: no {@code hidden} property). */
	default List<SimilarEntryView> toSimilar(SessionContext ctx, List<SimilarEntry> similar) {
		return similar.stream()
			.map(s -> ctx.fullAccess() ? (SimilarEntryView) toFullSimilar(s) : toNormalSimilar(s))
			.toList();
	}

	@Mapping(target = "year", source = "releaseDate")
	SimilarEntryResponse toNormalSimilar(SimilarEntry similar);

	@Mapping(target = "year", source = "releaseDate")
	FullSimilarEntryResponse toFullSimilar(SimilarEntry similar);

	default Integer year(LocalDate date) {
		return date == null ? null : date.getYear();
	}

}
