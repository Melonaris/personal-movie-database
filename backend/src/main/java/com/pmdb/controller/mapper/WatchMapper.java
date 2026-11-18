package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.controller.dto.watch.WatchEventResponse;
import com.pmdb.controller.dto.watch.WatchthroughResponse;
import com.pmdb.controller.dto.watch.WatchthroughsResponse;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.WatchthroughInfo;
import com.pmdb.model.Watchthroughs;
import com.pmdb.model.entity.WatchEvent;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Watch data → response DTOs. They are the same in both modes: they carry no {@code hidden} property, and what a
 * session may see is decided by the services before anything gets here.
 */
@Mapper
public interface WatchMapper {

	WatchEventResponse toResponse(WatchEvent event);

	List<WatchEventResponse> toEventResponses(List<WatchEvent> events);

	@Mapping(target = ".", source = "watchthrough")
	WatchthroughResponse toResponse(WatchthroughInfo info);

	WatchthroughsResponse toResponse(Watchthroughs watchthroughs);

	SeasonDto toSeasonDto(SeasonInfo season);

}
