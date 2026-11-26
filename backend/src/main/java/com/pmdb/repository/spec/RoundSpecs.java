package com.pmdb.repository.spec;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.RoundEntry;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/**
 * Specifications for the rows of submitted ranking rounds (step 23, plan.md → Feature 14). The hidden filter is
 * {@link VisibilitySpecs#ownerVisibleTo} on each row's entry, like the watch data.
 */
public final class RoundSpecs {

	/** Rows per stored round (one per entry; the ranking's round size). */
	static final int ROUND_SIZE = 5;

	private RoundSpecs() {
	}

	/**
	 * Rows of the rounds whose entries are all live entries the session may see (step 23.6, the export): a round is in
	 * or out <b>as a whole</b> (ranking-spec.md 15.5). In normal mode a round with a hidden entry is left out
	 * completely, so nothing tells that it exists; in both modes a round with a trashed entry is left out (the trash is
	 * not exported), and so is a round that lost a row when an entry was deleted permanently (fewer than 5 rows; a
	 * replay skips it too, plan.md → Feature 14 "Data model").
	 */
	public static Specification<RoundEntry> wholeRoundOfLiveEntries(SessionContext ctx) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return (root, query, cb) -> {
			Subquery<UUID> whole = query.subquery(UUID.class);
			Root<RoundEntry> row = whole.from(RoundEntry.class);
			Join<RoundEntry, Entry> entry = row.join("entry");
			whole.select(row.get("roundId"))
				.where(cb.isNull(entry.get("deletedAt")), VisibilitySpecs.ownerVisibleTo(ctx, entry, cb))
				.groupBy(row.get("roundId"))
				.having(cb.equal(cb.count(row.get("entryId")), (long) ROUND_SIZE));
			return root.get("roundId").in(whole);
		};
	}

}
