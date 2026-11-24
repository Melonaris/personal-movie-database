package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.filmmaker.FilmmakerResponse;
import com.pmdb.model.entity.Filmmaker;
import java.util.List;
import org.mapstruct.Mapper;

/** Directors and creators → response DTOs (step 20). One shape for both modes: filmmakers have no hidden flag. */
@Mapper
public interface FilmmakerMapper {

	FilmmakerResponse toResponse(Filmmaker filmmaker);

	List<FilmmakerResponse> toResponses(List<Filmmaker> filmmakers);

}
