package com.pmdb.controller.dto.ranking;

import java.util.List;

/**
 * A round to rank ({@code GET /api/ranking/round}, step 23.4): the 5 entries in display order and the token to send
 * back with the places. The same shape in both modes.
 */
public record RoundResponse(String token, List<RoundEntryResponse> entries) {
}
