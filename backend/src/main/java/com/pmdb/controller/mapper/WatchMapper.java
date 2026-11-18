package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.watch.WatchEventResponse;
import com.pmdb.model.entity.WatchEvent;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * Watch data → response DTOs. They are the same in both modes: they carry no {@code hidden} property, and what a
 * session may see is decided by the services before anything gets here.
 */
@Mapper
public interface WatchMapper {

	WatchEventResponse toResponse(WatchEvent event);

	List<WatchEventResponse> toEventResponses(List<WatchEvent> events);

}
