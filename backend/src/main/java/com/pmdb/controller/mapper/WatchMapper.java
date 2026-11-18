package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.entry.SeasonDto;
import com.pmdb.controller.dto.watch.ContinueWatchingResponse;
import com.pmdb.controller.dto.watch.WatchEventResponse;
import com.pmdb.controller.dto.watch.WatchthroughResponse;
import com.pmdb.controller.dto.watch.WatchthroughsResponse;
import com.pmdb.model.ContinueWatching;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.WatchthroughInfo;
import com.pmdb.model.Watchthroughs;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.security.SessionContext;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Watch data → response DTOs. They are the same in both modes: they carry no {@code hidden} property, and what a
 * session may see is decided by the services before anything gets here. Only the entry of "Continue watching" has
 * the session's shape; it goes through {@link EntryMapper}.
 * <p>
 * An abstract class rather than an interface so that {@link #toContinueWatching} can reach the {@link EntryMapper}.
 */
@Mapper
public abstract class WatchMapper {

	@Autowired
	protected EntryMapper entryMapper;

	public abstract WatchEventResponse toResponse(WatchEvent event);

	public abstract List<WatchEventResponse> toEventResponses(List<WatchEvent> events);

	@Mapping(target = ".", source = "watchthrough")
	public abstract WatchthroughResponse toResponse(WatchthroughInfo info);

	public abstract WatchthroughsResponse toResponse(Watchthroughs watchthroughs);

	public abstract SeasonDto toSeasonDto(SeasonInfo season);

	/** "Continue watching": each entry in the session's shape with its watchthrough in progress. */
	public List<ContinueWatchingResponse> toContinueWatching(SessionContext ctx, List<ContinueWatching> list) {
		return list.stream()
			.map(c -> new ContinueWatchingResponse(entryMapper.toView(ctx, c.entry()), toResponse(c.watchthrough())))
			.toList();
	}

}
