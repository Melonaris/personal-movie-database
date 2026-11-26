package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.ranking.RankingStatusResponse;
import com.pmdb.controller.dto.ranking.RoundEntryResponse;
import com.pmdb.controller.dto.ranking.RoundResponse;
import com.pmdb.controller.dto.ranking.RoundSubmitRequest;
import com.pmdb.model.PickedRound;
import com.pmdb.model.RankingStatus;
import com.pmdb.model.RoundPlace;
import com.pmdb.model.entity.Entry;
import java.time.LocalDate;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * The entry ranking's DTOs (step 23.4). The same in both modes: a round's entries are the ones the service picked from
 * the session's pool, and they carry only id, type, title, year and poster (never a {@code hidden} property or a
 * ranking value).
 */
@Mapper
public interface RankingMapper {

	RoundResponse toResponse(PickedRound round);

	@Mapping(target = "year", source = "releaseDate")
	RoundEntryResponse toRoundEntry(Entry entry);

	RankingStatusResponse toResponse(RankingStatus status);

	/** The submitted places; a missing list stays missing (the service refuses it like any other bad round). */
	default List<RoundPlace> toPlaces(List<RoundSubmitRequest.Place> places) {
		if (places == null) {
			return null;
		}
		return places.stream().map(p -> p == null ? null : new RoundPlace(p.entry(), p.place())).toList();
	}

	default Integer year(LocalDate date) {
		return date == null ? null : date.getYear();
	}

}
