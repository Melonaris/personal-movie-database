package com.pmdb.controller.dto.cast;

import java.util.UUID;

/** Either actor response shape: {@link PersonResponse} (normal mode) or {@link FullPersonResponse} (full mode). */
public sealed interface PersonView permits PersonResponse, FullPersonResponse {

	UUID id();

	String name();

}
