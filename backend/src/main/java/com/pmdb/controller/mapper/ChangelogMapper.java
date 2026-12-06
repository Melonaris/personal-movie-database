package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.changelog.ChangelogSectionResponse;
import com.pmdb.controller.dto.changelog.ChangelogVersionResponse;
import com.pmdb.model.ChangelogVersion;
import java.util.List;
import org.mapstruct.Mapper;

/** The changelog's versions → {@code GET /api/changelog} DTOs. */
@Mapper
public interface ChangelogMapper {

	List<ChangelogVersionResponse> toResponses(List<ChangelogVersion> versions);

	ChangelogVersionResponse toResponse(ChangelogVersion version);

	ChangelogSectionResponse toResponse(ChangelogVersion.Section section);

}
