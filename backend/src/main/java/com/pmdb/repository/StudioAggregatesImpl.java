package com.pmdb.repository;

import com.pmdb.model.CompanyBrowseQuery;
import com.pmdb.model.CompanyUsage;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Studio;
import jakarta.persistence.EntityManager;
import java.util.List;

/** {@link StudioAggregates}: the entries joined to their studios (see {@link CompanyAggregatesSupport}). */
class StudioAggregatesImpl implements StudioAggregates {

	private final EntityManager em;

	StudioAggregatesImpl(EntityManager em) {
		this.em = em;
	}

	@Override
	public List<CompanyUsage<Studio>> browse(SessionContext ctx, CompanyBrowseQuery query) {
		return CompanyAggregatesSupport.browse(em, ctx, query, Studio.class, "studios");
	}

}
