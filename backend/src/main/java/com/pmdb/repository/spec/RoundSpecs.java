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
 * {@link VisibilitySpecs#ownerVisibleTo} on each row's entry, like the watch data, and it always takes a round out as
 * a whole.
 */
public final class RoundSpecs {

	/** Rows of a picked and submitted round, and the most a stored round has. */
	static final int ROUND_SIZE = 5;

	/** The fewest rows a stored round has (step 32: a permanent delete shortens rounds; one row is no round). */
	static final int MIN_STORED_ROUND_SIZE = 2;

	private RoundSpecs() {
	}

	/**
	 * Rows of the rounds the session's export carries (step 23.6; step 32, plan.md → Feature 14 "Export, import and
	 * demo"), always <b>whole</b> (ranking-spec.md 15.5), never a part of a round whose other rows were filtered out:
	 * <ul>
	 * <li>a round with <b>any</b> row on a trashed entry, or on an entry the session can't see
	 * ({@link VisibilitySpecs#ownerVisibleTo}), is left out completely (the trash is not exported; in normal mode a round
	 * with a hidden entry is absent like one that never happened);</li>
	 * <li><b>normal mode</b> exports only rounds of 5 rows, so a round a permanent delete shortened never hints that a
	 * hidden entry might have been in it; <b>full mode</b> exports rounds of 2 to 5 rows;</li>
	 * <li>a round below 2 rows (left in a database from before step 32) is never exported.</li>
	 * </ul>
	 * Places are not renumbered here (the export closes legacy gaps, {@code ExportService}).
	 */
	public static Specification<RoundEntry> exportableRounds(SessionContext ctx) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		long fewest = ctx.fullAccess() ? MIN_STORED_ROUND_SIZE : ROUND_SIZE;
		return (root, query, cb) -> {
			Subquery<UUID> sized = query.subquery(UUID.class);
			Root<RoundEntry> row = sized.from(RoundEntry.class);
			sized.select(row.get("roundId"))
				.groupBy(row.get("roundId"))
				.having(cb.between(cb.count(row.get("entryId")), fewest, (long) ROUND_SIZE));

			Subquery<UUID> broken = query.subquery(UUID.class);
			Root<RoundEntry> other = broken.from(RoundEntry.class);
			Join<RoundEntry, Entry> entry = other.join("entry");
			broken.select(other.get("roundId"))
				.where(cb.or(cb.isNotNull(entry.get("deletedAt")),
						cb.not(VisibilitySpecs.ownerVisibleTo(ctx, entry, cb))));

			return cb.and(root.get("roundId").in(sized), cb.not(root.get("roundId").in(broken)));
		};
	}

}
