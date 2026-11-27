package com.pmdb.repository;

import com.pmdb.model.CompanyBrowseQuery;
import com.pmdb.model.CompanyUsage;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Network;
import jakarta.persistence.EntityManager;
import java.util.List;

/** {@link NetworkAggregates}: the entries joined to their networks (see {@link CompanyAggregatesSupport}). */
class NetworkAggregatesImpl implements NetworkAggregates {

	private final EntityManager em;

	NetworkAggregatesImpl(EntityManager em) {
		this.em = em;
	}

	@Override
	public List<CompanyUsage<Network>> browse(SessionContext ctx, CompanyBrowseQuery query) {
		return CompanyAggregatesSupport.browse(em, ctx, query, Network.class, "networks");
	}

}
