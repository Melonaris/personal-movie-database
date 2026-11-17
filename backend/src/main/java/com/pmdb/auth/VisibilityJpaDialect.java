package com.pmdb.auth;

import com.pmdb.model.entity.Entry;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import org.hibernate.Session;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.transaction.TransactionDefinition;

/**
 * Central hidden filtering: turns the Hibernate filter {@value Entry#VISIBLE_ONLY} on or off at the start of every
 * transaction, from the {@link SessionContext} of the current request.
 * <p>
 * The filter is {@code autoEnabled}, so every Hibernate session starts filtered (fail closed). It is only switched off
 * for a transaction that runs inside a full-access request. Hooking the transaction start (instead of a
 * HandlerInterceptor) is needed because open-in-view is off: there is no request-wide EntityManager an interceptor
 * could enable the filter on; each transaction gets its own.
 * <p>
 * This is the safety net. The queries in the repository layer also filter on {@code hidden} explicitly, from the
 * {@link SessionContext} they get as a required parameter, and queries that don't select {@code Entry} itself (tags,
 * genres, counts, ...) rely on that alone.
 */
public class VisibilityJpaDialect extends HibernateJpaDialect {

	@Override
	public Object beginTransaction(EntityManager entityManager, TransactionDefinition definition)
			throws SQLException {
		Object data = super.beginTransaction(entityManager, definition);
		Session session = entityManager.unwrap(Session.class);
		if (SessionContext.currentIsRestricted()) {
			session.enableFilter(Entry.VISIBLE_ONLY);
		}
		else {
			session.disableFilter(Entry.VISIBLE_ONLY);
		}
		return data;
	}

}
