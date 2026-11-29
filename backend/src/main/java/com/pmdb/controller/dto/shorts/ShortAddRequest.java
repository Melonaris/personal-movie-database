package com.pmdb.controller.dto.shorts;

import java.util.List;

/** {@code POST /api/entries/{id}/shorts}: the links to append, in order (1 to 20; checked by the service). */
public record ShortAddRequest(List<String> links) {
}
