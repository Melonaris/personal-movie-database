package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.controller.dto.tmdb.FullTmdbPreviewResponse;
import com.pmdb.controller.dto.tmdb.TmdbCastMemberDto;
import com.pmdb.controller.dto.tmdb.TmdbCompanyDto;
import com.pmdb.controller.dto.tmdb.TmdbComposerDto;
import com.pmdb.controller.dto.tmdb.TmdbFilmmakerDto;
import com.pmdb.controller.dto.tmdb.TmdbDiffResponse;
import com.pmdb.controller.dto.tmdb.TmdbGenreDto;
import com.pmdb.controller.dto.tmdb.TmdbKeywordDto;
import com.pmdb.controller.dto.tmdb.TmdbPreviewView;
import com.pmdb.controller.dto.tmdb.SimilarMediaResponse;
import com.pmdb.controller.dto.tmdb.TmdbRoleDto;
import com.pmdb.controller.dto.tmdb.TmdbSearchResultResponse;
import com.pmdb.controller.dto.tmdb.TmdbValuesResponse;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.SimilarMedia;
import com.pmdb.model.TmdbDiff;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import java.time.LocalDate;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** TMDB model values to response DTOs. The preview's shape is chosen by mode ({@link #toPreview}). */
@Mapper
public interface TmdbDtoMapper {

	@Mapping(target = "year", source = "releaseDate")
	TmdbSearchResultResponse toResult(TmdbSearchHit hit);

	List<TmdbSearchResultResponse> toResults(List<TmdbSearchHit> hits);

	/** Step 33: the Similar tab's titles. */
	@Mapping(target = "year", source = "releaseDate")
	SimilarMediaResponse toSimilar(SimilarMedia media);

	List<SimilarMediaResponse> toSimilarMedia(List<SimilarMedia> media);

	@Mapping(target = "genres", expression = "java(genres(values))")
	@Mapping(target = "composers", expression = "java(composers(values))")
	@Mapping(target = "directors", expression = "java(filmmakers(values.directorsIfCarried()))")
	@Mapping(target = "creators", expression = "java(filmmakers(values.creatorsIfCarried()))")
	@Mapping(target = "studios", expression = "java(companies(values.studiosIfCarried()))")
	@Mapping(target = "networks", expression = "java(companies(values.networksIfCarried()))")
	@Mapping(target = "seasonCount", expression = "java(seasonCount(values.seasons()))")
	@Mapping(target = "totalEpisodes", expression = "java(totalEpisodes(values.seasons()))")
	TmdbValuesResponse toValues(TmdbValues values);

	/**
	 * The preview in the session's shape: full mode gets {@code hidden}, pre-ticked when TMDB flags the title adult or
	 * softcore; normal mode gets {@link TmdbValuesResponse}, which has no such property.
	 */
	default TmdbPreviewView toPreview(SessionContext ctx, TmdbValues values) {
		return ctx.fullAccess() ? toFullPreview(values) : toValues(values);
	}

	@Mapping(target = "genres", expression = "java(genres(values))")
	@Mapping(target = "composers", expression = "java(composers(values))")
	@Mapping(target = "directors", expression = "java(filmmakers(values.directorsIfCarried()))")
	@Mapping(target = "creators", expression = "java(filmmakers(values.creatorsIfCarried()))")
	@Mapping(target = "studios", expression = "java(companies(values.studiosIfCarried()))")
	@Mapping(target = "networks", expression = "java(companies(values.networksIfCarried()))")
	@Mapping(target = "seasonCount", expression = "java(seasonCount(values.seasons()))")
	@Mapping(target = "totalEpisodes", expression = "java(totalEpisodes(values.seasons()))")
	@Mapping(target = "hidden", source = "adultOrSoftcore")
	FullTmdbPreviewResponse toFullPreview(TmdbValues values);

	SeasonDto toSeason(SeasonInfo season);

	/** Step 15: null (absent) when the values carry no composers at all (a diff side without them). */
	default List<TmdbComposerDto> composers(TmdbValues values) {
		return values.composersIfCarried() == null ? null
				: values.composers().stream().map(c -> new TmdbComposerDto(c.tmdbPersonId(), c.name())).toList();
	}

	/** Step 20: null (absent) when the values carry no such list (the other type, a diff side without it). */
	default List<TmdbFilmmakerDto> filmmakers(List<TmdbValues.FilmmakerRef> list) {
		return list == null ? null : list.stream().map(f -> new TmdbFilmmakerDto(f.tmdbPersonId(), f.name())).toList();
	}

	/** Step 21: null (absent) when the values carry no such list (networks of a movie, a diff side without it). */
	default List<TmdbCompanyDto> companies(List<TmdbValues.CompanyRef> list) {
		return list == null ? null : list.stream().map(c -> new TmdbCompanyDto(c.tmdbId(), c.name())).toList();
	}

	/** Null (absent) when the values carry no genres at all (a diff side without them). */
	default List<TmdbGenreDto> genres(TmdbValues values) {
		return values.genreNames() == null ? null
				: values.genres().stream().map(g -> new TmdbGenreDto(g.tmdbGenreId(), g.name())).toList();
	}

	/**
	 * The comparison screen: the two sides without a cast and keywords (neither is a field), the cast with its attached
	 * roles and the keywords not carried yet.
	 */
	default TmdbDiffResponse toDiff(TmdbDiff diff) {
		return new TmdbDiffResponse(diff.entryId(), diff.tmdbId(), diff.differing(), side(diff.current()),
				side(diff.tmdb()), toCast(diff.cast()), toKeywords(diff.keywords()));
	}

	/** One side of the comparison screen: {@link #toValues} without {@code cast} and {@code keywords}. */
	@Mapping(target = "genres", expression = "java(genres(values))")
	@Mapping(target = "composers", expression = "java(composers(values))")
	@Mapping(target = "directors", expression = "java(filmmakers(values.directorsIfCarried()))")
	@Mapping(target = "creators", expression = "java(filmmakers(values.creatorsIfCarried()))")
	@Mapping(target = "studios", expression = "java(companies(values.studiosIfCarried()))")
	@Mapping(target = "networks", expression = "java(companies(values.networksIfCarried()))")
	@Mapping(target = "seasonCount", expression = "java(seasonCount(values.seasons()))")
	@Mapping(target = "totalEpisodes", expression = "java(totalEpisodes(values.seasons()))")
	@Mapping(target = "cast", ignore = true)
	@Mapping(target = "keywords", ignore = true)
	TmdbValuesResponse side(TmdbValues values);

	/** Step 34: TMDB's keywords. */
	List<TmdbKeywordDto> toKeywords(List<TmdbValues.KeywordRef> keywords);

	TmdbKeywordDto toKeyword(TmdbValues.KeywordRef keyword);

	List<TmdbCastMemberDto> toCast(List<TmdbValues.CastMember> cast);

	TmdbCastMemberDto toCastMember(TmdbValues.CastMember member);

	TmdbRoleDto toRole(TmdbValues.Role role);

	default Integer year(LocalDate date) {
		return date == null ? null : date.getYear();
	}

	default Integer seasonCount(List<SeasonInfo> seasons) {
		return seasons == null || seasons.isEmpty() ? null : seasons.size();
	}

	default Integer totalEpisodes(List<SeasonInfo> seasons) {
		return seasons == null || seasons.isEmpty() ? null : seasons.stream().mapToInt(SeasonInfo::episodeCount).sum();
	}

}
