package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.controller.dto.tmdb.TmdbDiffResponse;
import com.pmdb.controller.dto.tmdb.TmdbSearchResultResponse;
import com.pmdb.controller.dto.tmdb.TmdbValuesResponse;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.TmdbDiff;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import java.time.LocalDate;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** TMDB model values to response DTOs. */
@Mapper
public interface TmdbDtoMapper {

	@Mapping(target = "year", source = "releaseDate")
	TmdbSearchResultResponse toResult(TmdbSearchHit hit);

	List<TmdbSearchResultResponse> toResults(List<TmdbSearchHit> hits);

	@Mapping(target = "genres", expression = "java(values.genreNames())")
	@Mapping(target = "seasonCount", expression = "java(seasonCount(values.seasons()))")
	@Mapping(target = "totalEpisodes", expression = "java(totalEpisodes(values.seasons()))")
	TmdbValuesResponse toValues(TmdbValues values);

	SeasonDto toSeason(SeasonInfo season);

	TmdbDiffResponse toDiff(TmdbDiff diff);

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
