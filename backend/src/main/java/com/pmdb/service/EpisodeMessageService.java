package com.pmdb.service;

import com.pmdb.model.EpisodeMessage;
import com.pmdb.model.EpisodeMessage.Episode;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EpisodeRelease;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.EpisodeReleaseRepository;
import java.time.Clock;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Sends the recorded releases to the notification service (step 35, plan.md → Feature 26 "Messages to the notification
 * service"): one message per series with everything unsent of it. A hidden series is sent as private, decided by the
 * entry as it is right before sending; a series that is no longer live is not sent. Log lines have counts and exception
 * types only.
 */
@Service
public class EpisodeMessageService {

	private static final Logger log = LoggerFactory.getLogger(EpisodeMessageService.class);

	private static final Comparator<Episode> ORDER = Comparator.comparingInt(Episode::season)
		.thenComparingInt(Episode::number);

	private final NotifyClient notify;

	private final EpisodeReleaseRepository releases;

	private final EntryRepository entries;

	private final Clock clock;

	public EpisodeMessageService(NotifyClient notify, EpisodeReleaseRepository releases, EntryRepository entries,
			Clock clock) {
		this.notify = notify;
		this.releases = releases;
		this.entries = entries;
		this.clock = clock;
	}

	/** Sends everything unsent. What fails stays unsent for the next run and never stops the others. */
	public void sendUnsent(SessionContext ctx) {
		if (!notify.configured()) {
			return;
		}
		Map<UUID, List<EpisodeRelease>> bySeries = releases.findUnsent(ctx)
			.stream()
			.collect(Collectors.groupingBy(r -> r.getEntry().getId(), LinkedHashMap::new, Collectors.toList()));
		if (bySeries.isEmpty()) {
			return;
		}
		int sent = 0;
		Map<String, Integer> failures = new TreeMap<>();
		for (Map.Entry<UUID, List<EpisodeRelease>> series : bySeries.entrySet()) {
			try {
				// read again right before sending: hidden or trashed since the release was recorded
				Entry entry = entries.findLive(ctx, series.getKey()).orElse(null);
				if (entry == null) {
					continue;
				}
				if (notify.send(message(entry, series.getValue()))) {
					releases.markSent(ctx, series.getValue(), clock.instant());
					sent++;
				}
				else {
					failures.merge("not taken", 1, Integer::sum);
				}
			}
			catch (RuntimeException e) {
				failures.merge(e.getClass().getSimpleName(), 1, Integer::sum);
			}
		}
		log.info("Episode messages: {} sent, failed: {}", sent, failures);
	}

	private static EpisodeMessage message(Entry entry, List<EpisodeRelease> released) {
		Episode first = released.stream()
			.map(r -> new Episode(r.getSeasonNumber(), r.getFirstEpisode()))
			.min(ORDER)
			.orElseThrow();
		Episode last = released.stream()
			.map(r -> new Episode(r.getSeasonNumber(), r.getLastEpisode()))
			.max(ORDER)
			.orElseThrow();
		return EpisodeMessage.of(entry.getId(), entry.getTitle(), entry.isHidden(), first, last);
	}

}
