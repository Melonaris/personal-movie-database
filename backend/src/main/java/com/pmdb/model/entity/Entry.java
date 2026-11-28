package com.pmdb.model.entity;

import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.model.field.EntryField;
import com.pmdb.model.field.FieldType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.Formula;

/**
 * A movie or series. Every user-facing column carries {@link EntryField}; see FieldMetadataService.
 * <p>
 * Load entries only through the {@code EntryRepository} methods that take a {@code SessionContext}: they add the
 * hidden filter ({@code VisibilitySpecs.visibleTo}), so hidden entries stay hidden in normal mode.
 * {@code @DynamicUpdate}: an update only writes the columns that changed, so a normal-mode edit never writes
 * {@code hidden}.
 */
@Entity
@Table(name = "entry")
@DynamicUpdate
public class Entry {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@EntryField(key = "type", label = "Type", type = FieldType.ENUM, required = true, needsInput = true)
	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private EntryType type;

	@EntryField(key = "status", label = "Status", type = FieldType.ENUM, needsInput = true)
	@Enumerated(EnumType.STRING)
	private EntryStatus status;

	@EntryField(key = "title", label = "Title", type = FieldType.TEXT, required = true, needsInput = true)
	@Column(nullable = false)
	private String title;

	@EntryField(key = "originalTitle", label = "Original title", type = FieldType.TEXT, needsInput = true)
	private String originalTitle;

	@EntryField(key = "releaseDate", label = "Release date", type = FieldType.DATE, needsInput = true)
	private LocalDate releaseDate;

	@EntryField(key = "description", label = "Description", type = FieldType.LONG_TEXT, needsInput = true)
	private String description;

	@EntryField(key = "posterPath", label = "Poster", type = FieldType.TEXT, searchable = false)
	private String posterPath;

	@EntryField(key = "tmdbId", label = "TMDB id", type = FieldType.NUMBER, min = 1)
	private Integer tmdbId;

	@EntryField(key = "runtimeMinutes", label = "Runtime", type = FieldType.DURATION, appliesTo = AppliesTo.MOVIE,
			min = 1, needsInput = true)
	private Integer runtimeMinutes;

	@EntryField(key = "seriesStatus", label = "Airing status", type = FieldType.ENUM, appliesTo = AppliesTo.SERIES,
			needsInput = true)
	@Enumerated(EnumType.STRING)
	private SeriesStatus seriesStatus;

	/**
	 * Added by {@code V7__trailer.sql} (step 16, plan.md → Feature 7), widened by {@code V15__trailer_dailymotion.sql}
	 * (step 29, Feature 21): the trailer key, never a URL: a bare YouTube video key or {@code dailymotion:<id>}
	 * ({@code TrailerLinks} turns a link into the key before it is written).
	 */
	@EntryField(key = "trailer", label = "Trailer", type = FieldType.TRAILER, searchable = false)
	@Column(name = "trailer_key")
	private String trailer;

	/** Full mode only: normal mode never sees, sets or hears about this field. */
	@EntryField(key = "hidden", label = "Hidden", type = FieldType.BOOLEAN, required = true, fullAccessOnly = true)
	@Column(nullable = false)
	private boolean hidden;

	private Instant deletedAt;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private Instant updatedAt;

	/**
	 * The entry ranking (step 23, plan.md → Feature 14, {@code V11__ranking.sql}): the Glicko-1 rating, its deviation
	 * (RD) and the number of submitted rounds the entry was part of; one shared value for both modes. <b>No
	 * {@code @EntryField}s</b>: they create no tasks, aren't in {@code /api/fields} and are never sent to the client
	 * (responses carry only the score computed from them). Every entry starts unranked at 1500 ± 500 with 0 rounds, and
	 * keeps its values when it leaves the ranking (trash, last watch log removed). Changed only by the ranking service
	 * ({@link #setRanking}).
	 * <p>
	 * <b>Ranking is not an edit</b> (step 23.4): the columns are {@code updatable = false}, so dirty checking never
	 * writes them and a round never runs {@link #onUpdate} ({@code updatedAt} stays). The ranking service writes them
	 * with {@code EntryRepository.updateRanking} (one {@code UPDATE} of the three columns) and keeps this entity in step
	 * with {@link #setRanking}. A new entry is inserted with the values it has.
	 */
	@Column(name = "rank_rating", nullable = false, updatable = false)
	private double rankRating = 1500;

	@Column(name = "rank_rd", nullable = false, updatable = false)
	private double rankRd = 500;

	@Column(name = "rank_rounds", nullable = false, updatable = false)
	private int rankRounds;

	/**
	 * The start day of the IN_PROGRESS watchthrough, if the entry has one (step 17: the search's sort-only key
	 * {@code watchStarted}, plan.md → Feature 8). Read-only; never part of a response, a field or a filter. It has no
	 * getter: only the search's sort reads it, by its path (review R77). A {@code @Formula} is part of every select of
	 * the entity; it is one index lookup per row (the partial unique index of the IN_PROGRESS row), not measurable at a
	 * personal library's size.
	 */
	@Formula("(select w.started_on from watchthrough w where w.entry_id = id and w.status = 'IN_PROGRESS')")
	private LocalDate watchStarted;

	/**
	 * The rating of a ranked eligible entry, else null (step 23.5: the search's sort-only key {@code score}, plan.md →
	 * Feature 14 "Closest readings"). Ranked = at least one round; eligible = with watch history (a watch event or a
	 * watchthrough of any status, as {@code EntrySpecs.hasWatchHistory()}), so unranked entries and entries that left
	 * the ranking (they keep their values) sort last in both directions. The score rises with the rating, so this is the
	 * score's order among the entries the session sees. Read-only and without a getter like {@link #watchStarted}: only
	 * the search's sort reads it, by its path; two index lookups per row.
	 */
	@Formula("(case when rank_rounds > 0 and (exists (select 1 from watch_event v where v.entry_id = id)"
			+ " or exists (select 1 from watchthrough t where t.entry_id = id)) then rank_rating end)")
	private Double scoreOrder;

	/**
	 * The composer (step 15, plan.md → Feature 6): a REFERENCE field registered by hand (an {@code @EntryField} only sits
	 * on basic columns), changed only through {@code ComposerService}.
	 */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "composer_id")
	private Composer composer;

	/**
	 * The directors of a movie (step 20, plan.md → Feature 11), in order ({@code entry_director.position}, 0 = first):
	 * a REFERENCE_LIST field registered by hand, changed only through {@code FilmmakerService}. Always empty for a series.
	 */
	@ManyToMany
	@JoinTable(name = "entry_director", joinColumns = @JoinColumn(name = "entry_id"),
			inverseJoinColumns = @JoinColumn(name = "filmmaker_id"))
	@OrderColumn(name = "position")
	private List<Filmmaker> directors = new ArrayList<>();

	/**
	 * The creators of a series (step 20), in order ({@code entry_creator.position}), like {@link #directors}. Always
	 * empty for a movie.
	 */
	@ManyToMany
	@JoinTable(name = "entry_creator", joinColumns = @JoinColumn(name = "entry_id"),
			inverseJoinColumns = @JoinColumn(name = "filmmaker_id"))
	@OrderColumn(name = "position")
	private List<Filmmaker> creators = new ArrayList<>();

	@ManyToMany
	@JoinTable(name = "entry_genre", joinColumns = @JoinColumn(name = "entry_id"),
			inverseJoinColumns = @JoinColumn(name = "genre_id"))
	private Set<Genre> genres = new HashSet<>();

	/**
	 * The studios (step 21, plan.md → Feature 12): TMDB's production companies or typed names, labels like genres with
	 * their own hidden flag. Changed only through {@code LabelService}.
	 */
	@ManyToMany
	@JoinTable(name = "entry_studio", joinColumns = @JoinColumn(name = "entry_id"),
			inverseJoinColumns = @JoinColumn(name = "studio_id"))
	private Set<Studio> studios = new HashSet<>();

	/** The networks of a series (step 21), like {@link #studios}. Always empty for a movie. */
	@ManyToMany
	@JoinTable(name = "entry_network", joinColumns = @JoinColumn(name = "entry_id"),
			inverseJoinColumns = @JoinColumn(name = "network_id"))
	private Set<Network> networks = new HashSet<>();

	@ManyToMany
	@JoinTable(name = "entry_tag", joinColumns = @JoinColumn(name = "entry_id"),
			inverseJoinColumns = @JoinColumn(name = "tag_id"))
	private Set<Tag> tags = new HashSet<>();

	/** Keys of the fields that are deliberately unknown (table {@code entry_unknown_field}). Maintained by FieldStateService. */
	@ElementCollection
	@CollectionTable(name = "entry_unknown_field", joinColumns = @JoinColumn(name = "entry_id"))
	@Column(name = "field_key", nullable = false)
	private Set<String> unknownFields = new HashSet<>();

	protected Entry() {
	}

	public Entry(EntryType type, String title) {
		this.type = type;
		this.title = title;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		if (createdAt == null) {
			createdAt = now;
		}
		updatedAt = now;
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public EntryType getType() {
		return type;
	}

	public void setType(EntryType type) {
		this.type = type;
	}

	public EntryStatus getStatus() {
		return status;
	}

	public void setStatus(EntryStatus status) {
		this.status = status;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public String getOriginalTitle() {
		return originalTitle;
	}

	public void setOriginalTitle(String originalTitle) {
		this.originalTitle = originalTitle;
	}

	public LocalDate getReleaseDate() {
		return releaseDate;
	}

	public void setReleaseDate(LocalDate releaseDate) {
		this.releaseDate = releaseDate;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public String getPosterPath() {
		return posterPath;
	}

	public void setPosterPath(String posterPath) {
		this.posterPath = posterPath;
	}

	public Integer getTmdbId() {
		return tmdbId;
	}

	public void setTmdbId(Integer tmdbId) {
		this.tmdbId = tmdbId;
	}

	public Integer getRuntimeMinutes() {
		return runtimeMinutes;
	}

	public void setRuntimeMinutes(Integer runtimeMinutes) {
		this.runtimeMinutes = runtimeMinutes;
	}

	public SeriesStatus getSeriesStatus() {
		return seriesStatus;
	}

	public void setSeriesStatus(SeriesStatus seriesStatus) {
		this.seriesStatus = seriesStatus;
	}

	public String getTrailer() {
		return trailer;
	}

	public void setTrailer(String trailer) {
		this.trailer = trailer;
	}

	public boolean isHidden() {
		return hidden;
	}

	public void setHidden(boolean hidden) {
		this.hidden = hidden;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	public void setDeletedAt(Instant deletedAt) {
		this.deletedAt = deletedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	/** Only for the import, which keeps the creation time of the exported entry; {@code @PrePersist} sets it otherwise. */
	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	/** The Glicko-1 rating of the ranking (1500 for an unranked entry); never sent to the client. */
	public double getRankRating() {
		return rankRating;
	}

	/** The rating deviation (RD) of the ranking (500 for an unranked entry); never sent to the client. */
	public double getRankRd() {
		return rankRd;
	}

	/** How many submitted rounds the entry was part of (0 = unranked); never sent to the client. */
	public int getRankRounds() {
		return rankRounds;
	}

	/**
	 * Only for the ranking service (a submitted round, or the import's replay): the new rating, RD and round count. On a
	 * stored entry this only changes the entity (the columns aren't updatable); the service writes the row itself.
	 */
	public void setRanking(double rating, double rd, int rounds) {
		if (rounds < 0) {
			throw new IllegalArgumentException("rounds must not be negative");
		}
		this.rankRating = rating;
		this.rankRd = rd;
		this.rankRounds = rounds;
	}

	/** Marks the entry as changed, e.g. when only an unknown marker changed. */
	public void touch() {
		updatedAt = Instant.now();
	}

	public Composer getComposer() {
		return composer;
	}

	/** The composer or null (none); only for ComposerService, which links or creates it. */
	public void setComposer(Composer composer) {
		this.composer = composer;
	}

	/** The movie's directors in order; only FilmmakerService changes the list. */
	public List<Filmmaker> getDirectors() {
		return directors;
	}

	/** The series' creators in order; only FilmmakerService changes the list. */
	public List<Filmmaker> getCreators() {
		return creators;
	}

	public Set<Genre> getGenres() {
		return genres;
	}

	public Set<Tag> getTags() {
		return tags;
	}

	/** The studios (step 21), hidden ones included; only LabelService changes them. */
	public Set<Studio> getStudios() {
		return studios;
	}

	/** The series' networks (step 21), hidden ones included; only LabelService changes them. */
	public Set<Network> getNetworks() {
		return networks;
	}

	/** Read-only view; change markers through FieldStateService only. */
	public Set<String> getUnknownFields() {
		return java.util.Collections.unmodifiableSet(unknownFields);
	}

	/** Only for FieldStateService, which keeps markers and column values consistent. */
	public void addUnknownMarker(String fieldKey) {
		unknownFields.add(fieldKey);
	}

	/** Only for FieldStateService, which keeps markers and column values consistent. */
	public void removeUnknownMarker(String fieldKey) {
		unknownFields.remove(fieldKey);
	}

}
