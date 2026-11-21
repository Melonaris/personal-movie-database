package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.model.entity.Person;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Not {@code @Transactional}: the race needs two real, committed transactions. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PersonUpdateTest {

	@Autowired
	EntityManager em;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	PlatformTransactionManager tm;

	@Test
	void aPictureChangeNeverWritesTheHiddenFlag() {
		TransactionTemplate tx = new TransactionTemplate(tm);
		TransactionTemplate separate = new TransactionTemplate(tm);
		separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		UUID id = tx.execute(s -> {
			Person p = new Person(null, "Race Actor", null);
			em.persist(p);
			return p.getId();
		});
		try {
			tx.executeWithoutResult(s -> {
				Person p = em.find(Person.class, id);
				assertThat(p.isHidden()).isFalse();
				// full mode hides the actor and commits meanwhile
				separate.executeWithoutResult(t -> jdbc.update("update person set hidden = true where id = ?", id));
				p.setPictureUrl("https://example.org/a.jpg");
				em.flush();
			});
			assertThat(jdbc.queryForObject("select hidden from person where id = ?", Boolean.class, id)).isTrue();
			assertThat(jdbc.queryForObject("select picture_url from person where id = ?", String.class, id))
				.isEqualTo("https://example.org/a.jpg");
		}
		finally {
			jdbc.update("delete from person where id = ?", id);
		}
	}

}
