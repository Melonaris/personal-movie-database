package com.pmdb.service;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.tmdb.TmdbSeries;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.spec.EntrySpecs;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/**
 * The daily episode check (step 35, plan.md → Feature 26 "The daily job"): looks up every series that isn't finished on
 * TMDB, lets {@link EpisodeUpdateService} write what came out and {@link EpisodeMessageService} tell the notification
 * service. Started by the schedule only ({@code
 * config/SchedulingConfig}), never by a request, and it answers nothing.
 * <p>
 * It is the one place that acts as {@link SessionContext#FULL} without a full session (ArchUnit-checked), so hidden
 * series are kept up to date too. Log lines have counts and exception types only: no title, id or key.
 */
@Service
public class EpisodeCheckService {

	private static final Logger log = LoggerFactory.getLogger(EpisodeCheckService.class);

	private final TmdbClient tmdb;

	private final EntryRepository entries;

	private final EpisodeUpdateService updates;

	private final EpisodeMessageService messages;

	public EpisodeCheckService(TmdbClient tmdb, EntryRepository entries, EpisodeUpdateService updates,
			EpisodeMessageService messages) {
		this.tmdb = tmdb;
		this.entries = entries;
		this.updates = updates;
		this.messages = messages;
	}

	/**
	 * One run: one series at a time, its TMDB requests first, then its own transaction. A series that fails is skipped
	 * until the next run and never stops the others. Then everything unsent goes out, one message per series. Without a
	 * TMDB key nothing happens.
	 */
	public void run() {
		if (!tmdb.configured()) {
			return;
		}
		SessionContext ctx = SessionContext.FULL;
		List<Entry> due = entries.findAllLive(ctx, EntrySpecs.dueForEpisodeCheck(), Sort.by("id"));
		int changed = 0;
		Map<String, Integer> failures = new TreeMap<>();
		for (Entry entry : due) {
			try {
				TmdbSeries series = tmdb.currentSeries(entry.getTmdbId());
				if (updates.apply(ctx, entry.getId(), entry.getTmdbId(), series)) {
					changed++;
				}
			}
			catch (RuntimeException e) {
				failures.merge(e.getClass().getSimpleName(), 1, Integer::sum);
			}
		}
		log.info("Episode check: {} series looked up, {} changed, failed: {}", due.size(), changed, failures);
		messages.sendUnsent(ctx);
	}

}
