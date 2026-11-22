package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.composer.ComposerResponse;
import com.pmdb.model.entity.Composer;
import java.util.List;
import org.mapstruct.Mapper;

/** Composers → response DTOs (step 15). One shape for both modes: composers have no hidden flag. */
@Mapper
public interface ComposerMapper {

	ComposerResponse toResponse(Composer composer);

	List<ComposerResponse> toResponses(List<Composer> composers);

}
