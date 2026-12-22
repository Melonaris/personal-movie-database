package com.pmdb.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.pmdb.repository.EntryRepository;
import org.junit.jupiter.api.Test;

/** Step 35: without a TMDB key the daily check does nothing at all. */
class EpisodeCheckWithoutKeyTest {

	@Test
	void nothingHappens() {
		TmdbClient tmdb = mock(TmdbClient.class); // configured() is false
		EntryRepository entries = mock(EntryRepository.class);
		EpisodeUpdateService updates = mock(EpisodeUpdateService.class);
		EpisodeMessageService messages = mock(EpisodeMessageService.class);
		new EpisodeCheckService(tmdb, entries, updates, messages).run();
		verify(entries, never()).findAllLive(any(), any(), any());
		verifyNoInteractions(updates, messages);
	}

}
