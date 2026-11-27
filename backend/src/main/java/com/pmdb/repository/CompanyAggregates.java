package com.pmdb.repository;

import com.pmdb.model.CompanyBrowseQuery;
import com.pmdb.model.CompanyUsage;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CompanyLabel;
import java.util.List;

/**
 * The Studios and Networks page's aggregates, shared by {@link StudioAggregates} and {@link NetworkAggregates} (Spring
 * Data fragments of the two repositories, implemented with the Criteria API in {@link CompanyAggregatesSupport}):
 * counting needs a join and a group, which a Specification can't do. Filtered like the genres': {@code ownerVisibleTo}
 * on the entry, {@code linkedLabelVisibleTo} on the label.
 *
 * @param <L> {@code Studio} or {@code Network}
 */
public interface CompanyAggregates<L extends CompanyLabel> {

	/**
	 * Every studio (or network) with at least one live entry the session can see, each with its count of those
	 * entries, in the query's order. Normal mode: one not hidden and only visible entries are counted (hidden entries
	 * and trashed ones never count); full mode: every one a live entry carries, hidden entries included.
	 */
	List<CompanyUsage<L>> browse(SessionContext ctx, CompanyBrowseQuery query);

}
