package com.pmdb.entry;

import com.pmdb.entry.EntryDtos.EntryWrite;
import com.pmdb.entry.EntryDtos.FullEntryRequest;
import com.pmdb.entry.EntryDtos.NormalEntryRequest;
import com.pmdb.security.SessionContext;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads a create / update body into the request DTO of the session's mode. In normal mode the body is read as
 * {@link NormalEntryRequest}, which has no {@code hidden} property, so a sent {@code hidden} is dropped silently
 * like any other unknown property.
 */
@Component
public class EntryRequestReader {

	private final ObjectMapper mapper;

	public EntryRequestReader(ObjectMapper mapper) {
		this.mapper = mapper;
	}

	public EntryWrite read(SessionContext ctx, JsonNode body) {
		if (body == null || body.isNull() || body.isMissingNode()) {
			return new EntryWrite(null, null);
		}
		if (ctx.fullAccess()) {
			return mapper.treeToValue(body, FullEntryRequest.class).toWrite();
		}
		return mapper.treeToValue(body, NormalEntryRequest.class).toWrite();
	}

}
