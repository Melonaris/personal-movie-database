package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.label.CompanyUsageResponse;
import com.pmdb.controller.dto.label.FullLabelResponse;
import com.pmdb.controller.dto.label.GenreUsageResponse;
import com.pmdb.controller.dto.label.LabelResponse;
import com.pmdb.controller.dto.label.LabelUpdateRequest;
import com.pmdb.controller.dto.label.LabelView;
import com.pmdb.controller.dto.label.TagUsageResponse;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.CompanyBrowseQuery;
import com.pmdb.model.CompanyUsage;
import com.pmdb.model.GenreBrowseQuery;
import com.pmdb.model.GenreUsage;
import com.pmdb.model.SessionContext;
import com.pmdb.model.TagBrowseQuery;
import com.pmdb.model.TagUsage;
import com.pmdb.model.entity.Label;
import com.pmdb.model.entity.CompanyLabel;
import com.pmdb.model.enums.CompanySort;
import com.pmdb.model.enums.GenreSort;
import com.pmdb.model.enums.TagSort;
import java.util.List;
import java.util.Locale;
import org.mapstruct.Mapper;

/**
 * Tags and genres → response DTOs. The response type is chosen by mode: {@link FullLabelResponse} (with
 * {@code hidden}) for full sessions, {@link LabelResponse} (no such property) for normal ones.
 */
@Mapper
public interface LabelMapper {

	default LabelView toView(SessionContext ctx, Label label) {
		return ctx.fullAccess() ? toFull(label) : toNormal(label);
	}

	default List<LabelView> toViews(SessionContext ctx, List<? extends Label> labels) {
		return labels.stream().map(l -> toView(ctx, l)).toList();
	}

	LabelResponse toNormal(Label label);

	FullLabelResponse toFull(Label label);

	/** The Genres page's query: {@code sort} {@code name} (default) or {@code entries}, anything else 400 {@code sort}. */
	default GenreBrowseQuery toGenreBrowseQuery(String q, String sort) {
		return new GenreBrowseQuery(q, genreSortOf(sort));
	}

	private static GenreSort genreSortOf(String raw) {
		if (raw == null || raw.isBlank()) {
			return GenreSort.NAME;
		}
		return switch (raw.strip().toLowerCase(Locale.ROOT)) {
			case "name" -> GenreSort.NAME;
			case "entries" -> GenreSort.ENTRIES;
			default -> throw new FieldValidationException("sort", "must be name or entries");
		};
	}

	/** The Genres page's rows in the session's shape (the genre's view follows {@link #toView}). */
	default List<GenreUsageResponse> toGenreUsages(SessionContext ctx, List<GenreUsage> usages) {
		return usages.stream().map(u -> new GenreUsageResponse(toView(ctx, u.genre()), u.entryCount())).toList();
	}

	/** The Studios and Networks page's query: {@code sort} {@code name} (default) or {@code entries}, anything else 400 {@code sort}. */
	default CompanyBrowseQuery toCompanyBrowseQuery(String q, String sort) {
		return new CompanyBrowseQuery(q, companySortOf(sort));
	}

	private static CompanySort companySortOf(String raw) {
		if (raw == null || raw.isBlank()) {
			return CompanySort.NAME;
		}
		return switch (raw.strip().toLowerCase(Locale.ROOT)) {
			case "name" -> CompanySort.NAME;
			case "entries" -> CompanySort.ENTRIES;
			default -> throw new FieldValidationException("sort", "must be name or entries");
		};
	}

	/** The Studios and Networks page's rows in the session's shape (the label's view follows {@link #toView}). */
	default List<CompanyUsageResponse> toCompanyUsages(SessionContext ctx,
			List<? extends CompanyUsage<? extends CompanyLabel>> usages) {
		return usages.stream().map(u -> new CompanyUsageResponse(toView(ctx, u.label()), u.entryCount())).toList();
	}

	/** The Tags page's query: {@code sort} {@code name} (default) or {@code entries}, anything else 400 {@code sort}. */
	default TagBrowseQuery toTagBrowseQuery(String q, String sort) {
		return new TagBrowseQuery(q, tagSortOf(sort));
	}

	private static TagSort tagSortOf(String raw) {
		if (raw == null || raw.isBlank()) {
			return TagSort.NAME;
		}
		return switch (raw.strip().toLowerCase(Locale.ROOT)) {
			case "name" -> TagSort.NAME;
			case "entries" -> TagSort.ENTRIES;
			default -> throw new FieldValidationException("sort", "must be name or entries");
		};
	}

	/** The Tags page's rows in the session's shape (the tag's view follows {@link #toView}). */
	default List<TagUsageResponse> toTagUsages(SessionContext ctx, List<TagUsage> usages) {
		return usages.stream().map(u -> new TagUsageResponse(toView(ctx, u.tag()), u.entryCount())).toList();
	}

	/**
	 * The {@code hidden} value of an update, for the service: only a full session's value is read at all; a normal
	 * session's is dropped whatever it is, like any unknown property.
	 */
	default Boolean hiddenOf(SessionContext ctx, LabelUpdateRequest request) {
		return ctx.fullAccess() && request != null ? HiddenFlag.parse(request.hidden()) : null;
	}

}
