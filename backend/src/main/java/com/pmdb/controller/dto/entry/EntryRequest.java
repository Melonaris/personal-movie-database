package com.pmdb.controller.dto.entry;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.pmdb.controller.dto.cast.CastPickRequest;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.service.TrailerLinks;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Create ({@code POST /api/entries}) and update ({@code PATCH /api/entries/{id}}) body.
 * <p>
 * <b>PATCH semantics: only the properties present in the JSON change.</b> Jackson only calls the setter of a property
 * that is in the body, and every setter records its field key in {@link #getPresentFields()}. So
 * {@code {"description": null}} clears the description (MISSING), a body without {@code description} leaves it as
 * it is, and {@code {"unknownFields": ["description"]}} marks it unknown. On create, an absent or null field is
 * MISSING.
 * <ul>
 * <li>{@code tags} / {@code genres}: lists of names (field keys {@code tag} / {@code genre}); null or empty removes
 * them</li>
 * <li>{@code tmdbGenreIds}: TMDB genre ids (of the entry's TMDB title) to apply, resolved by the server to the genre
 * with that {@code tmdb_genre_id} (created with it if there is none). Like {@code genres} it sets field
 * {@code genre}; when both are present, the entry gets the union. Needs the entry's {@code tmdbId}.</li>
 * <li>{@code studios} / {@code networks} (step 21): lists of names like {@code genres} (field keys {@code studio} /
 * {@code network}; networks are for series only); {@code tmdbStudioIds} / {@code tmdbNetworkIds}: TMDB ids of the
 * entry's TMDB title's studios / networks, like {@code tmdbGenreIds} (with names, the entry gets the union)</li>
 * <li>{@code directors} / {@code creators} (step 20): a movie's directors, a series' creators, as names in order (at
 * most 20, each 1 to 300 characters after trimming; the same name twice ignoring case counts once); a present list
 * replaces the whole list, null or empty clears it. {@code tmdbDirectorIds} / {@code tmdbCreatorIds}: TMDB person ids
 * of the entry's TMDB title's candidates instead (not both for one field). Field keys {@code director} /
 * {@code creator}.</li>
 * <li>{@code seasons}: series only; replaces all seasons of the series (null or empty removes them). Not a field:
 * {@code seasonCount} and {@code totalEpisodes} are computed from them.</li>
 * <li>{@code addCast} (step 13): roles picked from the TMDB cast of the entry's TMDB title
 * ({@code [{tmdbPersonId, tmdbCharacter, character, voice}]}, at most 200), only ever added, never one the entry
 * already has; not a field. The server resolves every pick against TMDB (see {@code CastService.resolve}).</li>
 * <li>{@code removeCast} (review R60): ids of the entry's roles to remove (the comparison screen's unticked attached
 * roles; at most 200; update only). An id that is no role of the entry the session may see changes nothing; not a
 * field.</li>
 * <li>{@code addTags} (step 34): tag names to add (the chosen TMDB keywords; at most 500, none blank), linked like
 * {@code tags} by name but only ever added, never replacing or removing a tag; with {@code tags} in the same request
 * they are added after it. Not a field.</li>
 * <li>{@code lastWatchedOn}: create only, with the status {@code WATCHED}: when the title was last watched; the new
 * entry gets one watch event (movie) or one FINISHED watchthrough ending that day (series). Not a field; ignored on
 * update.</li>
 * <li>{@code collectionIds} (step 28): create only, the collections the new entry joins (at most 20; one the session
 * can't use is 400 {@code collectionIds[n]} "is not a collection"). Not a field; ignored on update.</li>
 * <li>{@code unknownFields}: field keys to mark as deliberately unknown</li>
 * <li>{@code hidden}: full mode only. Kept as the raw JSON value and only interpreted for a full session (see the
 * entry mapper): a typed {@code Boolean} would turn {@code "hidden":"x"} into a 400 in normal mode and so reveal the
 * property. This way normal mode ignores any value exactly like an unknown property.</li>
 * </ul>
 * Bean Validation checks the number bounds; they match the {@code @EntryField} min / max (EntryRequestValidationTest
 * keeps them in sync). Everything else (required fields, fields of the other type, unknown markers) is checked by
 * the services.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class EntryRequest {

	private final Set<String> presentFields = new LinkedHashSet<>();

	private EntryType type;

	private EntryStatus status;

	private String title;

	private String originalTitle;

	private LocalDate releaseDate;

	private String description;

	private String posterPath;

	@Min(value = 1, message = "must be at least 1")
	private Integer tmdbId;

	@Min(value = 1, message = "must be at least 1")
	private Integer runtimeMinutes;

	private SeriesStatus seriesStatus;

	/** step 16: a YouTube or Dailymotion link, or a stored key (stored as the key; blank or null clears it) */
	@Size(max = TrailerLinks.MAX_LENGTH, message = TrailerLinks.MESSAGE)
	private String trailer;

	/** step 15: a composer name (linked ignoring case or created; blank or null clears it) */
	private String composer;

	/** step 15: TMDB's person id of one of the entry's TMDB title's composers */
	@Min(value = 1, message = "must be at least 1")
	private Integer tmdbComposerId;

	/** step 20: a movie's directors, names in order (linked ignoring case or created; null or empty clears them) */
	@Size(max = 200, message = "must have at most 200 items")
	private List<String> directors;

	/** step 20: TMDB person ids of directors of the entry's TMDB title, in order */
	@Size(max = 200, message = "must have at most 200 items")
	private List<@NotNull(message = "must only contain TMDB person ids") @Min(value = 1, message = "must only contain TMDB person ids") Integer> tmdbDirectorIds;

	/** step 20: a series' creators, names in order, like {@code directors} */
	@Size(max = 200, message = "must have at most 200 items")
	private List<String> creators;

	/** step 20: TMDB person ids of creators of the entry's TMDB title, in order */
	@Size(max = 200, message = "must have at most 200 items")
	private List<@NotNull(message = "must only contain TMDB person ids") @Min(value = 1, message = "must only contain TMDB person ids") Integer> tmdbCreatorIds;

	private List<String> tags;

	private List<String> genres;

	private List<@NotNull(message = "must only contain TMDB genre ids") @Min(value = 1, message = "must only contain TMDB genre ids") Integer> tmdbGenreIds;

	/** step 21: studios, names like {@code genres} */
	private List<String> studios;

	/** step 21: TMDB company ids of the entry's TMDB title's studios, like {@code tmdbGenreIds} */
	@Size(max = 200, message = "must have at most 200 items")
	private List<@NotNull(message = "must only contain TMDB company ids") @Min(value = 1, message = "must only contain TMDB company ids") Integer> tmdbStudioIds;

	/** step 21: a series' networks, names like {@code genres} */
	private List<String> networks;

	/** step 21: TMDB network ids of the entry's TMDB title's networks, like {@code tmdbGenreIds} */
	@Size(max = 200, message = "must have at most 200 items")
	private List<@NotNull(message = "must only contain TMDB network ids") @Min(value = 1, message = "must only contain TMDB network ids") Integer> tmdbNetworkIds;

	private List<@Valid SeasonDto> seasons;

	@Size(max = 200, message = "must have at most 200 items")
	private List<@NotNull(message = "must not be null") @Valid CastPickRequest> addCast;

	@Size(max = 200, message = "must have at most 200 items")
	private List<@NotNull(message = "must only contain role ids") UUID> removeCast;

	@Size(max = 500, message = "must have at most 500 items")
	private List<@NotBlank(message = "must be a name") String> addTags;

	private LocalDate lastWatchedOn;

	/** step 28: create only, the collections the new entry joins (the service checks them) */
	private List<UUID> collectionIds;

	private Set<@NotBlank(message = "must only contain field keys") String> unknownFields;

	private Object hidden;

	/** The field keys of the properties the JSON contained (PATCH: only these change). */
	@JsonIgnore
	public Set<String> getPresentFields() {
		return Collections.unmodifiableSet(presentFields);
	}

	private void present(String key) {
		presentFields.add(key);
	}

	public EntryType getType() {
		return type;
	}

	public void setType(EntryType type) {
		this.type = type;
		present("type");
	}

	public EntryStatus getStatus() {
		return status;
	}

	public void setStatus(EntryStatus status) {
		this.status = status;
		present("status");
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
		present("title");
	}

	public String getOriginalTitle() {
		return originalTitle;
	}

	public void setOriginalTitle(String originalTitle) {
		this.originalTitle = originalTitle;
		present("originalTitle");
	}

	public LocalDate getReleaseDate() {
		return releaseDate;
	}

	public void setReleaseDate(LocalDate releaseDate) {
		this.releaseDate = releaseDate;
		present("releaseDate");
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
		present("description");
	}

	public String getPosterPath() {
		return posterPath;
	}

	public void setPosterPath(String posterPath) {
		this.posterPath = posterPath;
		present("posterPath");
	}

	public Integer getTmdbId() {
		return tmdbId;
	}

	public void setTmdbId(Integer tmdbId) {
		this.tmdbId = tmdbId;
		present("tmdbId");
	}

	public Integer getRuntimeMinutes() {
		return runtimeMinutes;
	}

	public void setRuntimeMinutes(Integer runtimeMinutes) {
		this.runtimeMinutes = runtimeMinutes;
		present("runtimeMinutes");
	}

	public SeriesStatus getSeriesStatus() {
		return seriesStatus;
	}

	public void setSeriesStatus(SeriesStatus seriesStatus) {
		this.seriesStatus = seriesStatus;
		present("seriesStatus");
	}

	public String getTrailer() {
		return trailer;
	}

	public void setTrailer(String trailer) {
		this.trailer = trailer;
		present("trailer");
	}

	public String getComposer() {
		return composer;
	}

	public void setComposer(String composer) {
		this.composer = composer;
		present("composer");
	}

	public Integer getTmdbComposerId() {
		return tmdbComposerId;
	}

	/** Like {@code composer}, it puts the field key {@code composer} into the present fields. */
	public void setTmdbComposerId(Integer tmdbComposerId) {
		this.tmdbComposerId = tmdbComposerId;
		present("composer");
	}

	public List<String> getDirectors() {
		return directors;
	}

	public void setDirectors(List<String> directors) {
		this.directors = directors;
		present("director");
	}

	public List<Integer> getTmdbDirectorIds() {
		return tmdbDirectorIds;
	}

	/** Like {@code directors}, it puts the field key {@code director} into the present fields; null counts as empty. */
	public void setTmdbDirectorIds(List<Integer> tmdbDirectorIds) {
		this.tmdbDirectorIds = tmdbDirectorIds == null ? List.of() : tmdbDirectorIds;
		present("director");
	}

	public List<String> getCreators() {
		return creators;
	}

	public void setCreators(List<String> creators) {
		this.creators = creators;
		present("creator");
	}

	public List<Integer> getTmdbCreatorIds() {
		return tmdbCreatorIds;
	}

	/** Like {@code creators}, it puts the field key {@code creator} into the present fields; null counts as empty. */
	public void setTmdbCreatorIds(List<Integer> tmdbCreatorIds) {
		this.tmdbCreatorIds = tmdbCreatorIds == null ? List.of() : tmdbCreatorIds;
		present("creator");
	}

	public List<String> getTags() {
		return tags;
	}

	public void setTags(List<String> tags) {
		this.tags = tags;
		present("tag");
	}

	public List<String> getGenres() {
		return genres;
	}

	public void setGenres(List<String> genres) {
		this.genres = genres;
		present("genre");
	}

	public List<Integer> getTmdbGenreIds() {
		return tmdbGenreIds;
	}

	/** Present (even as null or empty) means: apply these TMDB genres; null counts as an empty list. */
	public void setTmdbGenreIds(List<Integer> tmdbGenreIds) {
		this.tmdbGenreIds = tmdbGenreIds == null ? List.of() : tmdbGenreIds;
		present("genre");
	}

	public List<String> getStudios() {
		return studios;
	}

	/** Step 21: the studios' names, like {@code genres}; puts the field key {@code studio} into the present fields. */
	public void setStudios(List<String> studios) {
		this.studios = studios;
		present("studio");
	}

	public List<Integer> getTmdbStudioIds() {
		return tmdbStudioIds;
	}

	/** Like {@code tmdbGenreIds} (step 21): puts the field key {@code studio} into the present fields; null is empty. */
	public void setTmdbStudioIds(List<Integer> tmdbStudioIds) {
		this.tmdbStudioIds = tmdbStudioIds == null ? List.of() : tmdbStudioIds;
		present("studio");
	}

	public List<Integer> getTmdbNetworkIds() {
		return tmdbNetworkIds;
	}

	/** Like {@code tmdbGenreIds} (step 21): puts the field key {@code network} into the present fields; null is empty. */
	public void setTmdbNetworkIds(List<Integer> tmdbNetworkIds) {
		this.tmdbNetworkIds = tmdbNetworkIds == null ? List.of() : tmdbNetworkIds;
		present("network");
	}

	public List<String> getNetworks() {
		return networks;
	}

	/** Step 21: the networks' names, like {@code genres}; puts the field key {@code network} into the present fields. */
	public void setNetworks(List<String> networks) {
		this.networks = networks;
		present("network");
	}

	public List<SeasonDto> getSeasons() {
		return seasons;
	}

	public void setSeasons(List<SeasonDto> seasons) {
		this.seasons = seasons;
		present("seasons");
	}

	public List<CastPickRequest> getAddCast() {
		return addCast;
	}

	/** Not a field (no field key in {@link #getPresentFields()}): roles to add, null or empty = none. */
	public void setAddCast(List<CastPickRequest> addCast) {
		this.addCast = addCast;
	}

	public List<UUID> getRemoveCast() {
		return removeCast;
	}

	/** Not a field (no field key in {@link #getPresentFields()}): ids of roles to remove, null or empty = none. */
	public void setRemoveCast(List<UUID> removeCast) {
		this.removeCast = removeCast;
	}

	public List<String> getAddTags() {
		return addTags;
	}

	/** Step 34, not a field (no field key in {@link #getPresentFields()}): tag names to add, null or empty = none. */
	public void setAddTags(List<String> addTags) {
		this.addTags = addTags;
	}

	public LocalDate getLastWatchedOn() {
		return lastWatchedOn;
	}

	/** Not a field (no field key in {@link #getPresentFields()}): create only, see the class comment. */
	public void setLastWatchedOn(LocalDate lastWatchedOn) {
		this.lastWatchedOn = lastWatchedOn;
	}

	public List<UUID> getCollectionIds() {
		return collectionIds;
	}

	/**
	 * Not a field (no field key in {@link #getPresentFields()}): create only, the ids of the collections the new entry
	 * joins in the create's transaction (step 28); ignored on update.
	 */
	public void setCollectionIds(List<UUID> collectionIds) {
		this.collectionIds = collectionIds;
	}

	public Set<String> getUnknownFields() {
		return unknownFields;
	}

	public void setUnknownFields(Set<String> unknownFields) {
		this.unknownFields = unknownFields;
	}

	/** The raw {@code hidden} value; interpreted only for full sessions. */
	public Object getHidden() {
		return hidden;
	}

	public void setHidden(Object hidden) {
		this.hidden = hidden;
	}

}
