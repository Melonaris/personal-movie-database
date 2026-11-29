package com.pmdb.controller.dto.shorts;

import java.util.List;
import java.util.UUID;

/** {@code PUT /api/entries/{id}/shorts/order}: every short of the entry, each once, in the new order. */
public record ShortOrderRequest(List<UUID> ids) {
}
