package com.pmdb.service;

import static com.pmdb.service.Inputs.input;
import static com.pmdb.service.Inputs.movie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.EntryWithStates;
import com.pmdb.security.SessionContext;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

/**
 * "hidden is only writable in full mode" is enforced in the service itself, whatever the caller passes in. Every test
 * rolls back.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class EntryServiceTest {

	@Autowired
	EntryService entries;

	@Test
	void aNormalSessionCreatesVisibleEntriesWhateverTheInputSays() {
		EntryWithStates created = entries.create(SessionContext.NORMAL, movie("New").hidden(true).build());
		assertThat(created.entry().isHidden()).isFalse();
		assertThat(created.fieldStates()).doesNotContainKey("hidden");
	}

	@Test
	void aNormalSessionNeverChangesTheHiddenFlag() {
		UUID hidden = entries.create(SessionContext.FULL, movie("Secret").hidden(true).build()).entry().getId();
		UUID visible = entries.create(SessionContext.FULL, movie("Plain").build()).entry().getId();
		assertThat(entries.get(SessionContext.FULL, hidden).entry().isHidden()).isTrue();

		entries.update(SessionContext.NORMAL, visible, input().set("title", "Plain 2").hidden(true).build());
		assertThat(entries.get(SessionContext.FULL, visible).entry().isHidden()).isFalse();
		// and a hidden entry is simply not there for it
		assertThatThrownBy(() -> entries.update(SessionContext.NORMAL, hidden, input().hidden(false).build()))
			.isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> entries.get(SessionContext.NORMAL, hidden)).isInstanceOf(NotFoundException.class);

		entries.update(SessionContext.FULL, hidden, input().hidden(false).build());
		assertThat(entries.get(SessionContext.NORMAL, hidden).entry().getTitle()).isEqualTo("Secret");
	}

}
