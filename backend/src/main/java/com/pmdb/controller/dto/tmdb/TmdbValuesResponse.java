package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.LocalDate;
import java.util.List;

/**
 * TMDB's values for one movie or series, with the entry's property names ({@code GET /api/tmdb/preview}, and both
 * sides of the comparison screen). A property is absent when TMDB doesn't provide it. {@code genres} are
 * {@code {tmdbGenreId, name}} (genres the session must not see are left out); to apply them, the client sends their
 * ids as {@code EntryRequest.tmdbGenreIds}; {@code seasons} (series only) are what {@code seasonCount} and
 * {@code totalEpisodes} are computed from. {@code composers} (step 15) are TMDB's composer candidates, best first; the
 * client sends the chosen one's {@code tmdbPersonId} as {@code EntryRequest.tmdbComposerId} (on the comparison screen's
 * current side: the entry's composer). {@code trailer} (step 16) is the YouTube key of TMDB's trailer (on the
 * current side: the entry's); the client sends it as {@code EntryRequest.trailer}. {@code directors} (step 20, movies) and {@code creators}
 * (series) are TMDB's candidates in TMDB's order; the client sends the ticked ones' {@code tmdbPersonId}s as
 * {@code EntryRequest.tmdbDirectorIds} / {@code tmdbCreatorIds} (on the current side: the entry's list).
 * {@code studios} (step 21) and {@code networks} (series) are TMDB's production companies and networks in TMDB's order,
 * {@code {tmdbId, name}}, without those whose label the session must not see; the client sends the ticked ones' ids as
 * {@code EntryRequest.tmdbStudioIds} / {@code tmdbNetworkIds} (on the current side: the entry's labels). {@code cast} (step 13, the preview only; absent on the comparison screen's
 * sides) is the first 20 actors to pick roles from, none ticked (actors the session must not see are left out
 * before the 20 are taken). {@code keywords} (step 34, the preview only; absent on the comparison screen's sides) are
 * TMDB's keywords in TMDB's order, offered as tags; the client sends the ticked names as {@code EntryRequest.addTags}.
 * The full-mode preview is {@link FullTmdbPreviewResponse}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TmdbValuesResponse(EntryType type, Integer tmdbId, String title, String originalTitle,
		LocalDate releaseDate, String description, String posterPath, Integer runtimeMinutes, SeriesStatus seriesStatus,
		List<TmdbGenreDto> genres, List<TmdbComposerDto> composers, String trailer,
		List<TmdbFilmmakerDto> directors, List<TmdbFilmmakerDto> creators, List<TmdbCompanyDto> studios,
		List<TmdbCompanyDto> networks, List<SeasonDto> seasons, Integer seasonCount, Integer totalEpisodes,
		List<TmdbCastMemberDto> cast, List<TmdbKeywordDto> keywords) implements TmdbPreviewView {
}
