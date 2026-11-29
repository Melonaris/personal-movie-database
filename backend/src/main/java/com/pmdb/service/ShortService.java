package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.SessionContext;
import com.pmdb.model.ShortPreview;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EntryShort;
import com.pmdb.repository.EntryShortRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The shorts of an entry (step 30, plan.md → Feature 22): list, add (all or none), order and remove. Every call loads
 * the entry first ({@link EntryService#load}): an entry that is hidden from the session, in the trash or missing is
 * the same bare 404, and so is a short id that is not this entry's. Changes leave {@code entry.updatedAt} alone, like
 * the entry page's role changes.
 * <p>
 * Adding reads YouTube's titles ({@link ShortTitles}) between two transactions, so no database connection waits for
 * YouTube: the links are checked, the titles read, and the links checked again and written. The second check catches
 * a change in between (another tab).
 */
@Service
public class ShortService {

	/** At most this many shorts per entry (D8), so also per add. */
	public static final int MAX_PER_ENTRY = 20;

	public static final String EMPTY = "Paste a link first";

	public static final String ALREADY_ADDED = "That short is already added";

	public static final String TOO_MANY = "20 shorts at most. Remove one to add another.";

	public static final String LIST_CHANGED = "The list has changed. Reload it.";

	private final EntryService entries;

	private final EntryShortRepository shorts;

	private final ShortTitles titles;

	private final TransactionTemplate write;

	private final TransactionTemplate read;

	public ShortService(EntryService entries, EntryShortRepository shorts, ShortTitles titles,
			PlatformTransactionManager transactions) {
		this.entries = entries;
		this.shorts = shorts;
		this.titles = titles;
		this.write = new TransactionTemplate(transactions);
		this.read = new TransactionTemplate(transactions);
		this.read.setReadOnly(true);
	}

	/**
	 * The key and YouTube's title of a link that is on no entry yet (the add dialog shows it before the entry exists).
	 * Nothing of the library is read. 400 {@code link} for a link that is no accepted one.
	 */
	public ShortPreview preview(String link) {
		String key = ShortLinks.key(link);
		if (key == null) {
			throw new FieldValidationException("link", ShortLinks.MESSAGE);
		}
		return new ShortPreview(key, titles.of(List.of(key)).get(key));
	}

	/** The shorts of a live entry the session may see, in order (404 otherwise). */
	@Transactional(readOnly = true)
	public List<EntryShort> list(SessionContext ctx, UUID entryId) {
		Entry entry = entries.load(ctx, entryId);
		return shorts.findForEntry(ctx, entry.getId());
	}

	/**
	 * Appends the links in their order, all or none, and answers the whole list. 400 {@code links} for none, and
	 * {@code links[n]} for a link that is no accepted one ({@link ShortLinks#MESSAGE}), one the entry already has or
	 * that is twice in the request, and one beyond the 20 on the entry.
	 */
	public List<EntryShort> add(SessionContext ctx, UUID entryId, List<String> links) {
		List<String> keys = read.execute(s -> {
			Entry entry = entries.load(ctx, entryId);
			return keysToAdd(links, shorts.findForEntry(ctx, entry.getId()));
		});
		Map<String, String> found = titles.of(keys);
		return write.execute(s -> {
			Entry entry = entries.load(ctx, entryId);
			List<EntryShort> current = shorts.findForEntry(ctx, entry.getId());
			List<String> again = keysToAdd(links, current);
			int next = current.stream().mapToInt(EntryShort::getPosition).max().orElse(-1) + 1;
			for (String key : again) {
				shorts.save(new EntryShort(entry, key, found.get(key), next++));
			}
			shorts.flush();
			return shorts.findForEntry(ctx, entry.getId());
		});
	}

	/**
	 * Saves the order: {@code ids} must be exactly the entry's shorts (each once), else 400 {@code ids}
	 * {@link #LIST_CHANGED}. Answers the list.
	 */
	@Transactional
	public List<EntryShort> order(SessionContext ctx, UUID entryId, List<UUID> ids) {
		Entry entry = entries.load(ctx, entryId);
		List<EntryShort> current = shorts.findForEntry(ctx, entry.getId());
		Map<UUID, EntryShort> byId = new LinkedHashMap<>();
		current.forEach(s -> byId.put(s.getId(), s));
		if (ids == null || ids.size() != current.size() || !byId.keySet().equals(new HashSet<>(ids))) {
			throw new FieldValidationException("ids", LIST_CHANGED);
		}
		for (int i = 0; i < ids.size(); i++) {
			byId.get(ids.get(i)).setPosition(i);
		}
		shorts.flush();
		return shorts.findForEntry(ctx, entry.getId());
	}

	/** Removes one short of the entry (404 for an id that is not this entry's). */
	@Transactional
	public void remove(SessionContext ctx, UUID entryId, UUID shortId) {
		Entry entry = entries.load(ctx, entryId);
		shorts.remove(ctx, shorts.findOwned(ctx, entry.getId(), shortId).orElseThrow(NotFoundException::new));
	}

	/** The keys of {@code links} in order, or the 400 with every refused link. */
	private static List<String> keysToAdd(List<String> links, List<EntryShort> current) {
		if (links == null || links.isEmpty()) {
			throw new FieldValidationException("links", EMPTY);
		}
		Set<String> taken = new HashSet<>();
		current.forEach(s -> taken.add(s.getVideoKey()));
		int room = MAX_PER_ENTRY - current.size();
		Map<String, String> errors = new LinkedHashMap<>();
		List<String> keys = new ArrayList<>();
		for (int i = 0; i < links.size(); i++) {
			String field = "links[" + i + "]";
			if (i >= MAX_PER_ENTRY) {
				// a request is never longer than an entry may hold: one answer for the rest
				errors.put(field, TOO_MANY);
				break;
			}
			String key = ShortLinks.key(links.get(i));
			if (key == null) {
				errors.put(field, ShortLinks.MESSAGE);
			}
			else if (!taken.add(key)) {
				errors.put(field, ALREADY_ADDED);
			}
			else if (keys.size() >= room) {
				errors.put(field, TOO_MANY);
			}
			else {
				keys.add(key);
			}
		}
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		return keys;
	}

}
