package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.LocalDate;
import java.util.List;

/**
 * The preview in full mode: {@link TmdbValuesResponse} plus {@code hidden}, the default of the hide toggle: true when
 * TMDB flags the title {@code adult} or {@code softcore} (the user can untick it). Normal mode gets
 * {@link TmdbValuesResponse}, which has no such property at all.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullTmdbPreviewResponse(EntryType type, Integer tmdbId, String title, String originalTitle,
		LocalDate releaseDate, String description, String posterPath, Integer runtimeMinutes, SeriesStatus seriesStatus,
		List<TmdbGenreDto> genres, List<TmdbComposerDto> composers, String trailer,
		List<TmdbFilmmakerDto> directors, List<TmdbFilmmakerDto> creators, List<TmdbCompanyDto> studios,
		List<TmdbCompanyDto> networks, List<SeasonDto> seasons, Integer seasonCount, Integer totalEpisodes,
		List<TmdbCastMemberDto> cast, List<TmdbKeywordDto> keywords, boolean hidden) implements TmdbPreviewView {
}
