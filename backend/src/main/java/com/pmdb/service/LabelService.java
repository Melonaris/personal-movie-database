package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.EntryInput;
import com.pmdb.model.CompanyBrowseQuery;
import com.pmdb.model.CompanyUsage;
import com.pmdb.model.GenreBrowseQuery;
import com.pmdb.model.GenreUsage;
import com.pmdb.model.ImportedEntry;
import com.pmdb.model.SessionContext;
import com.pmdb.model.TagBrowseQuery;
import com.pmdb.model.TagUsage;
import com.pmdb.model.VisibleLabels;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.CompanyRef;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.entity.CompanyLabel;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Label;
import com.pmdb.model.entity.Network;
import com.pmdb.model.entity.Studio;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.enums.LabelKind;
import com.pmdb.repository.GenreRepository;
import com.pmdb.repository.NetworkRepository;
import com.pmdb.repository.StudioRepository;
import com.pmdb.repository.TagRepository;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tags, genres and (step 21) studios and networks: lists for autocomplete, the {@code hidden} flag (full mode only), and the hidden-link rules for an
 * entry's labels. Hiding a label hides only the label, never the entries carrying it.
 * <p>
 * Names are linked <b>ignoring case</b>, like search, the TMDB diff and the genre backfill compare them (review R12):
 * "comfort" links the existing "Comfort", which keeps its spelling, and case variants in one write count once (the
 * first spelling stays). Case duplicates created before that stay until the schema enforces it (review R25).
 * <ul>
 * <li><b>Normal mode</b> only sees and changes an entry's visible labels. Hidden labels stay linked, untouched,
 * exactly like the entry's {@code hidden} column. A name is linked to the visible label of that name; if there is
 * none, a new visible label is created, even if a hidden one has that name (tags are unique on (lower(name), hidden), so
 * this never conflicts and never reveals the hidden one).</li>
 * <li><b>Full mode</b> sees and sets all labels. A name keeps the label the entry already has with that name;
 * otherwise it takes the visible label, then the hidden one, then creates a visible one.</li>
 * <li><b>TMDB genres</b> ({@code tmdbGenreIds}, plan.md: "a hidden genre is still linked (it's TMDB data), just not
 * shown") are resolved by {@code tmdb_genre_id}, never by name: the genre with that id is linked whether it is hidden
 * or not, so there is never a visible duplicate of a hidden genre. If there is none, a genre without a TMDB id with
 * the same name (ignoring case) gets the id when exactly one such genre is a candidate (backfill; normal mode only
 * considers visible ones); otherwise a new visible genre is created with the id. In normal mode the TMDB title's genres
 * whose genre is hidden are linked too (the preview left them out, so the client could not choose them). Hidden
 * genres are then left out of everything a normal session is shown, so it sees no difference.</li>
 * <li><b>Studios and networks</b> (step 21, plan.md → Feature 12) follow the genres' rules ({@link CompanyKind}); TMDB
 * ones by their TMDB id ({@code tmdbStudioIds} / {@code tmdbNetworkIds}).</li>
 * </ul>
 */
@Service
@Transactional
public class LabelService {

	private static final Comparator<Label> BY_NAME = Comparator.comparing(Label::getName,
			String.CASE_INSENSITIVE_ORDER);

	private final TagRepository tags;

	private final GenreRepository genres;

	private final StudioRepository studios;

	private final NetworkRepository networks;

	private final TmdbTitles tmdbTitles;

	private final CompanyKind<Studio> studioKind;

	private final CompanyKind<Network> networkKind;

	public LabelService(TagRepository tags, GenreRepository genres, StudioRepository studios,
			NetworkRepository networks, TmdbTitles tmdbTitles) {
		this.tags = tags;
		this.genres = genres;
		this.studios = studios;
		this.networks = networks;
		this.tmdbTitles = tmdbTitles;
		// lambdas, so the repository calls stay in this class (ArchitectureTest: link-only methods, SessionContext)
		this.studioKind = new CompanyKind<>("studio", Entry::getStudios, TmdbValues::studios,
				(ctx, n, h) -> studios.findNamed(ctx, n, h), (ctx, id) -> studios.findForLinking(ctx, id),
				(ctx, n) -> studios.findWithoutTmdbId(ctx, n), (id, n, h) -> studios.save(new Studio(id, n, h)));
		this.networkKind = new CompanyKind<>("network", Entry::getNetworks, TmdbValues::networks,
				(ctx, n, h) -> networks.findNamed(ctx, n, h), (ctx, id) -> networks.findForLinking(ctx, id),
				(ctx, n) -> networks.findWithoutTmdbId(ctx, n), (id, n, h) -> networks.save(new Network(id, n, h)));
	}

	/**
	 * What linking a studio or a network needs (step 21), per kind: the field key, the entry's links, the TMDB title's
	 * candidates, the label of a name, the link-only label of a TMDB id, the backfill candidates and a new label.
	 */
	private record CompanyKind<L extends CompanyLabel>(String field, Function<Entry, Set<L>> links,
			Function<TmdbValues, List<CompanyRef>> ofTitle, Named<L> named, ForLinking<L> forLinking,
			WithoutTmdbId<L> withoutTmdbId, Creator<L> create) {
	}

	@FunctionalInterface
	private interface ForLinking<L> {

		Optional<L> find(SessionContext ctx, int tmdbId);

	}

	@FunctionalInterface
	private interface WithoutTmdbId<L> {

		List<L> find(SessionContext ctx, String name);

	}

	@FunctionalInterface
	private interface Named<L> {

		Optional<L> find(SessionContext ctx, String name, boolean hidden);

	}

	@FunctionalInterface
	private interface Creator<L> {

		L create(Integer tmdbId, String name, boolean hidden);

	}

	// -----------------------------------------------------------------------------------------------------------------
	// Lists and the hidden flag
	// -----------------------------------------------------------------------------------------------------------------

	/** Labels for autocomplete and filters: in normal mode only visible ones used by visible entries. */
	@Transactional(readOnly = true)
	public List<? extends Label> search(SessionContext ctx, LabelKind kind, String q, int limit) {
		return switch (kind) {
			case TAG -> tags.search(ctx, q, limit);
			case GENRE -> genres.search(ctx, q, limit);
			case STUDIO -> studios.search(ctx, q, limit);
			case NETWORK -> networks.search(ctx, q, limit);
		};
	}

	/**
	 * The Genres page (docs/drafts/genres-page.md): every genre a live entry the session can see carries, with the count
	 * of those entries, filtered by the name and sorted as the query says. Normal mode never lists a hidden genre or one
	 * only hidden or trashed entries carry.
	 */
	@Transactional(readOnly = true)
	public List<GenreUsage> browseGenres(SessionContext ctx, GenreBrowseQuery query) {
		return genres.browse(ctx, query);
	}

	/**
	 * The Studios and Networks page (plan.md → Feature 17): every studio a live entry the session can see carries, with
	 * the count of those entries, like {@link #browseGenres}. Normal mode never lists a hidden studio or one only hidden
	 * or trashed entries carry.
	 */
	@Transactional(readOnly = true)
	public List<CompanyUsage<Studio>> browseStudios(SessionContext ctx, CompanyBrowseQuery query) {
		return studios.browse(ctx, query);
	}

	/** The Studios and Networks page's networks, like {@link #browseStudios}. */
	@Transactional(readOnly = true)
	public List<CompanyUsage<Network>> browseNetworks(SessionContext ctx, CompanyBrowseQuery query) {
		return networks.browse(ctx, query);
	}

	/**
	 * The Tags page (docs/drafts/tags-page.md): every tag a live entry the session can see carries, with the count of
	 * those entries, filtered by the name and sorted as the query says. Normal mode never lists a hidden tag or one only
	 * hidden or trashed entries carry.
	 */
	@Transactional(readOnly = true)
	public List<TagUsage> browseTags(SessionContext ctx, TagBrowseQuery query) {
		return tags.browse(ctx, query);
	}

	/**
	 * Sets a label's hidden flag, in full mode only: for a normal session (or {@code hidden == null}) nothing changes
	 * and the label is returned as it is (404 if the session can't see it).
	 * <p>
	 * Tags are unique on (lower(name), hidden) (V2, review R25): if a tag with the same name, ignoring case, already has the target flag, the
	 * two are merged (its entries are relinked to that tag and this one is deleted), and the merged tag is returned with
	 * its own spelling. So hiding "Comfort" also merges it into a hidden "comfort".
	 */
	public Label update(SessionContext ctx, LabelKind kind, UUID id, Boolean hidden) {
		Label label = find(ctx, kind, id);
		if (!ctx.fullAccess() || hidden == null || label.isHidden() == hidden) {
			return label;
		}
		if (label instanceof Genre g) {
			g.setHidden(hidden);
			return g;
		}
		if (label instanceof CompanyLabel c) {
			c.setHidden(hidden); // step 21: like a genre (no merge: names are not unique, V9)
			return c;
		}
		Tag tag = (Tag) label;
		Tag twin = tags.findNamed(ctx, tag.getName(), hidden).orElse(null);
		if (twin == null) {
			tag.setHidden(hidden);
			return tag;
		}
		tags.merge(ctx, tag, twin);
		return twin;
	}

	/**
	 * Full mode only: deletes a tag and, by cascade, its links to every entry (live, hidden or trashed alike). A normal
	 * session never gets here ({@code FullAccessLabelController}); if it did, the tag would be an unknown id.
	 */
	public void deleteTag(SessionContext ctx, UUID id) {
		if (!ctx.fullAccess()) {
			throw new NotFoundException();
		}
		Tag tag = tags.find(ctx, id).orElseThrow(NotFoundException::new);
		tags.remove(ctx, tag);
	}

	private Label find(SessionContext ctx, LabelKind kind, UUID id) {
		Optional<? extends Label> label = switch (kind) {
			case TAG -> tags.find(ctx, id);
			case GENRE -> genres.find(ctx, id);
			case STUDIO -> studios.find(ctx, id);
			case NETWORK -> networks.find(ctx, id);
		};
		return label.orElseThrow(NotFoundException::new);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// An entry's labels
	// -----------------------------------------------------------------------------------------------------------------

	/** The entry's tags the session may see, sorted by name. */
	public List<Tag> visibleTags(SessionContext ctx, Entry entry) {
		return entry.getTags().stream().filter(t -> ctx.fullAccess() || !t.isHidden()).sorted(BY_NAME).toList();
	}

	/** The entry's genres the session may see, sorted by name. */
	public List<Genre> visibleGenres(SessionContext ctx, Entry entry) {
		return visible(ctx, entry.getGenres());
	}

	/** The entry's studios the session may see, sorted by name (step 21). */
	public List<Studio> visibleStudios(SessionContext ctx, Entry entry) {
		return visible(ctx, entry.getStudios());
	}

	/** The series' networks the session may see, sorted by name (step 21). */
	public List<Network> visibleNetworks(SessionContext ctx, Entry entry) {
		return visible(ctx, entry.getNetworks());
	}

	/** All of the entry's labels the session may see. */
	public VisibleLabels visible(SessionContext ctx, Entry entry) {
		return new VisibleLabels(visibleTags(ctx, entry), visibleGenres(ctx, entry), visibleStudios(ctx, entry),
				visibleNetworks(ctx, entry));
	}

	private static <L extends Label> List<L> visible(SessionContext ctx, Set<L> labels) {
		return labels.stream().filter(l -> ctx.fullAccess() || !l.isHidden()).sorted(BY_NAME).toList();
	}

	/**
	 * Applies the {@code tag} / {@code genre} part of a validated write: a present list replaces the labels the
	 * session may see (null or empty removes them); absent ones stay as they are. {@code addTags} (step 34) are added
	 * after {@code tags}.
	 */
	public void apply(SessionContext ctx, Entry entry, EntryInput input) {
		if (input.present().contains("tag")) {
			setTags(ctx, entry, names(input.tags()));
		}
		if (!input.addTags().isEmpty()) {
			addTags(ctx, entry, names(input.addTags()));
		}
		if (input.present().contains("genre")) {
			setGenres(ctx, entry, names(input.genres()), input.tmdbGenreIds());
		}
		if (input.present().contains("studio")) {
			setCompanies(ctx, studioKind, entry, names(input.studios()), input.tmdbStudioIds());
		}
		if (input.present().contains("network")) {
			setCompanies(ctx, networkKind, entry, names(input.networks()), input.tmdbNetworkIds());
		}
	}

	/**
	 * Studios and networks (step 21): the genres' rules. A present list replaces the labels the session may see; in
	 * normal mode hidden links stay untouched. A name keeps the label the entry has with that name, else takes the
	 * visible label of that name (TMDB ones first), in full mode then the hidden one, else a new visible one is created.
	 * TMDB ids ({@code tmdbStudioIds} / {@code tmdbNetworkIds}) are resolved like TMDB genres ({@link #companyFor});
	 * with names, the entry gets the union.
	 */
	private <L extends CompanyLabel> void setCompanies(SessionContext ctx, CompanyKind<L> kind, Entry entry,
			Set<String> names, List<Integer> tmdbIds) {
		// resolve TMDB's first: it may fail (validation, TMDB unavailable) before anything changed; an empty list resolves
		// nothing, so it neither asks TMDB nor needs a TMDB id (unlike genres, nothing is added on its own; review R106)
		Set<L> fromTmdb = tmdbIds == null || tmdbIds.isEmpty() ? Set.of() : tmdbCompanies(ctx, kind, entry, tmdbIds);
		Set<L> current = kind.links().apply(entry);
		Set<L> result = new LinkedHashSet<>();
		if (!ctx.fullAccess()) {
			current.stream().filter(L::isHidden).forEach(result::add); // hidden links stay untouched
		}
		for (String name : names) {
			result.add(current(ctx, current, name)
				.or(() -> kind.named().find(ctx, name, false))
				.or(() -> kind.named().find(ctx, name, true))
				.orElseGet(() -> kind.create().create(null, name, false)));
		}
		result.addAll(fromTmdb);
		current.retainAll(result);
		current.addAll(result);
	}

	/**
	 * The studios or networks for the given TMDB ids of the entry's TMDB title; each id must be one of the title's on
	 * TMDB. Unlike genres, normal mode does not add the title's hidden ones on its own (plan.md Feature 12 → "As
	 * built"): the user ticks which ones the entry gets, and a hidden one is linked only when its id is sent (residual
	 * risk 4).
	 */
	private <L extends CompanyLabel> Set<L> tmdbCompanies(SessionContext ctx, CompanyKind<L> kind, Entry entry,
			List<Integer> ids) {
		if (entry.getTmdbId() == null) {
			throw new FieldValidationException(kind.field(), "TMDB " + kind.field() + "s need the entry's TMDB id");
		}
		List<CompanyRef> title = kind.ofTitle().apply(tmdbTitles.fetchForEntry(ctx, entry.getType(), entry.getTmdbId()));
		Set<L> result = new LinkedHashSet<>();
		for (Integer id : ids) {
			CompanyRef ref = title.stream().filter(c -> c.tmdbId().equals(id)).findFirst()
				.orElseThrow(() -> new FieldValidationException(kind.field(),
						"TMDB " + kind.field() + " " + id + " is not a " + kind.field() + " of this title on TMDB"));
			result.add(companyFor(ctx, kind, ref));
		}
		return result;
	}

	/**
	 * The one studio or network of a TMDB one (the genres' rule): by its TMDB id (hidden or not, link-only), else the one
	 * label without a TMDB id of that name the session may see gets the id (backfill), else a new visible one.
	 */
	private <L extends CompanyLabel> L companyFor(SessionContext ctx, CompanyKind<L> kind, CompanyRef ref) {
		return kind.forLinking().find(ctx, ref.tmdbId()).orElseGet(() -> {
			List<L> sameName = kind.withoutTmdbId().find(ctx, ref.name());
			if (sameName.size() == 1) {
				L label = sameName.getFirst();
				label.setTmdbId(ref.tmdbId());
				return label;
			}
			return kind.create().create(ref.tmdbId(), ref.name(), false);
		});
	}

	/** The stripped names, without case duplicates (the first spelling stays). */
	private static Set<String> names(List<String> raw) {
		Map<String, String> byLowerCase = new LinkedHashMap<>();
		if (raw != null) {
			raw.forEach(n -> byLowerCase.putIfAbsent(n.strip().toLowerCase(Locale.ROOT), n.strip()));
		}
		return new LinkedHashSet<>(byLowerCase.values());
	}

	/**
	 * The label among the entry's current ones that a name keeps, ignoring case (an exact spelling first, for case
	 * duplicates of genres, which V2 doesn't forbid, review R25; in full mode a visible and a hidden label may differ
	 * only in case). Normal mode only considers visible ones.
	 */
	private static <L extends Label> Optional<L> current(SessionContext ctx, Set<L> current, String name) {
		return current.stream()
			.filter(l -> l.getName().equalsIgnoreCase(name) && (ctx.fullAccess() || !l.isHidden()))
			.min(Comparator.comparing((L l) -> !l.getName().equals(name)));
	}

	private void setTags(SessionContext ctx, Entry entry, Set<String> names) {
		Set<Tag> current = entry.getTags();
		Set<Tag> result = new LinkedHashSet<>();
		if (!ctx.fullAccess()) {
			current.stream().filter(Tag::isHidden).forEach(result::add); // hidden links stay untouched
		}
		for (String name : names) {
			result.add(tagFor(ctx, current, name));
		}
		current.retainAll(result);
		current.addAll(result);
	}

	/**
	 * Step 34 ({@code addTags}, the chosen TMDB keywords): only adds, by the same rule as {@link #setTags}, so a tag the
	 * entry already has with that name (ignoring case; normal mode only considers its visible tags) stays as it is and
	 * nothing is removed. In normal mode a name is never linked to a hidden tag, so a hidden tag of that name (on this
	 * entry or anywhere) is neither touched nor revealed: a visible one is linked or created instead.
	 */
	private void addTags(SessionContext ctx, Entry entry, Set<String> names) {
		Set<Tag> current = entry.getTags();
		for (String name : names) {
			current.add(tagFor(ctx, current, name));
		}
	}

	/**
	 * The tag a name links to: the entry's own of that name ({@link #current}), else the visible tag, in full mode then
	 * the hidden one ({@code findNamed} in normal mode never finds a hidden tag), else a new visible tag.
	 */
	private Tag tagFor(SessionContext ctx, Set<Tag> current, String name) {
		return current(ctx, current, name)
			.or(() -> tags.findNamed(ctx, name, false))
			.or(() -> tags.findNamed(ctx, name, true))
			.orElseGet(() -> tags.save(new Tag(name, false)));
	}

	/** Step 34: {@code addTags} must be names (Bean Validation checks it for requests; this for every caller). */
	public static void validateAddTags(EntryInput input, Map<String, String> errors) {
		if (input.addTags().stream().anyMatch(n -> n == null || n.isBlank())) {
			errors.put("addTags", "must be a list of names");
		}
	}

	private void setGenres(SessionContext ctx, Entry entry, Set<String> names, List<Integer> tmdbGenreIds) {
		// resolve TMDB genres first: it may fail (validation, TMDB unavailable) before anything changed
		Set<Genre> fromTmdb = tmdbGenreIds == null ? Set.of() : tmdbGenres(ctx, entry, tmdbGenreIds);
		Set<Genre> current = entry.getGenres();
		Set<Genre> result = new LinkedHashSet<>();
		if (!ctx.fullAccess()) {
			current.stream().filter(Genre::isHidden).forEach(result::add); // hidden links stay untouched
		}
		for (String name : names) {
			Genre genre = current(ctx, current, name)
				.or(() -> genres.findNamed(ctx, name, false))
				.or(() -> genres.findNamed(ctx, name, true))
				.orElseGet(() -> genres.save(new Genre(null, name)));
			result.add(genre);
		}
		result.addAll(fromTmdb);
		current.retainAll(result);
		current.addAll(result);
	}

	/**
	 * The genres for the given TMDB genre ids of the entry's TMDB title, plus, in normal mode, the title's TMDB genres
	 * whose genre is hidden. Each id must be one of the title's genres on TMDB.
	 */
	private Set<Genre> tmdbGenres(SessionContext ctx, Entry entry, List<Integer> ids) {
		if (entry.getTmdbId() == null) {
			throw new FieldValidationException("genre", "TMDB genres need the entry's TMDB id");
		}
		List<GenreRef> title = tmdbTitles.fetchForEntry(ctx, entry.getType(), entry.getTmdbId()).genres();
		Map<Integer, GenreRef> byId = new LinkedHashMap<>();
		title.forEach(g -> byId.put(g.tmdbGenreId(), g));
		Set<Genre> result = new LinkedHashSet<>();
		for (Integer id : ids) {
			GenreRef ref = byId.get(id);
			if (ref == null) {
				throw new FieldValidationException("genre", "TMDB genre " + id + " is not a genre of this title on TMDB");
			}
			result.add(genreFor(ctx, ref));
		}
		if (!ctx.fullAccess()) {
			for (GenreRef ref : title) {
				genres.findForLinking(ctx, ref.tmdbGenreId()).filter(Genre::isHidden).ifPresent(result::add);
			}
		}
		return result;
	}

	/** The one genre of a TMDB genre: by its TMDB id (hidden or not), else backfilled by name, else a new one. */
	private Genre genreFor(SessionContext ctx, GenreRef ref) {
		return genres.findForLinking(ctx, ref.tmdbGenreId()).orElseGet(() -> {
			List<Genre> sameName = genres.findWithoutTmdbId(ctx, ref.name());
			if (sameName.size() == 1) {
				Genre g = sameName.getFirst();
				g.setTmdbGenreId(ref.tmdbGenreId());
				return g;
			}
			return genres.save(new Genre(ref.tmdbGenreId(), ref.name()));
		});
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Import
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Links the tags and genres of an import file to a new entry, by name ignoring case like everywhere else. Only a
	 * full session's {@code hidden} flags count: a label that has to be created is created hidden then; in normal mode
	 * every label is visible, and a name is linked to the visible label of that name (never to a hidden one, never a
	 * "name already exists"). Existing labels keep their own flag. A genre with a TMDB genre id is linked like a TMDB
	 * genre ({@link #genreFor}), so there is no duplicate of it.
	 */
	public void link(SessionContext ctx, Entry entry, List<ImportedEntry.Label> tagList,
			List<ImportedEntry.Label> genreList) {
		for (ImportedEntry.Label l : tagList) {
			boolean hidden = ctx.fullAccess() && l.hidden();
			entry.getTags()
				.add(tags.findNamed(ctx, l.name(), hidden).orElseGet(() -> tags.save(new Tag(l.name(), hidden))));
		}
		for (ImportedEntry.Label l : genreList) {
			entry.getGenres().add(importedGenre(ctx, l));
		}
	}

	/**
	 * Step 21: links the studios and networks of an import file to a new entry like {@link #importedGenre}: one with a
	 * TMDB id like a TMDB one ({@link #companyFor}: by id, else backfilled by name, never duplicated), unless a full
	 * session's file marks it hidden; otherwise by name ignoring case (never a hidden one in normal mode), else created
	 * (hidden only for a full session's hidden one).
	 */
	public void linkCompanies(SessionContext ctx, Entry entry, List<ImportedEntry.Company> studioList,
			List<ImportedEntry.Company> networkList) {
		for (ImportedEntry.Company c : studioList) {
			entry.getStudios().add(importedCompany(ctx, studioKind, c));
		}
		for (ImportedEntry.Company c : networkList) {
			entry.getNetworks().add(importedCompany(ctx, networkKind, c));
		}
	}

	private <L extends CompanyLabel> L importedCompany(SessionContext ctx, CompanyKind<L> kind,
			ImportedEntry.Company c) {
		boolean hidden = ctx.fullAccess() && c.hidden();
		String name = c.name().strip();
		if (c.tmdbId() != null && !hidden) {
			return companyFor(ctx, kind, new CompanyRef(c.tmdbId(), name));
		}
		Optional<L> existing = c.tmdbId() != null ? kind.forLinking().find(ctx, c.tmdbId())
				: kind.named().find(ctx, name, hidden);
		return existing.orElseGet(() -> kind.create().create(c.tmdbId(), name, hidden));
	}

	private Genre importedGenre(SessionContext ctx, ImportedEntry.Label l) {
		boolean hidden = ctx.fullAccess() && l.hidden();
		if (l.tmdbGenreId() != null && !hidden) {
			return genreFor(ctx, new GenreRef(l.tmdbGenreId(), l.name()));
		}
		Optional<Genre> existing = l.tmdbGenreId() != null ? genres.findForLinking(ctx, l.tmdbGenreId())
				: genres.findNamed(ctx, l.name(), hidden);
		return existing.orElseGet(() -> {
			Genre genre = genres.save(new Genre(l.tmdbGenreId(), l.name()));
			genre.setHidden(hidden);
			return genre;
		});
	}

}
