package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.shorts.ShortResponse;
import com.pmdb.controller.dto.shorts.ShortTitleResponse;
import com.pmdb.model.ShortPreview;
import com.pmdb.model.entity.EntryShort;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Shorts → response DTOs (step 30). The same in both modes: the service decides what the session may see. */
@Mapper
public interface ShortMapper {

	@Mapping(target = "video", source = "videoKey")
	ShortResponse toResponse(EntryShort entryShort);

	List<ShortResponse> toResponses(List<EntryShort> shorts);

	ShortTitleResponse toResponse(ShortPreview preview);

}
