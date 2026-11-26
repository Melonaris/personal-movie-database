package com.pmdb.model;

import com.pmdb.model.entity.Entry;
import java.util.List;

/**
 * A round picked for the session (step 23.4, plan.md → Feature 14 "Endpoints and hidden mode"): its 5 entries in
 * display order and the round token the submit must send back. Nothing is stored until the round is submitted.
 */
public record PickedRound(String token, List<Entry> entries) {
}
