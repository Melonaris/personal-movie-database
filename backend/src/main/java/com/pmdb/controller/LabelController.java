package com.pmdb.controller;

import com.pmdb.controller.dto.label.CompanyUsageResponse;
import com.pmdb.controller.dto.label.GenreUsageResponse;
import com.pmdb.controller.dto.label.LabelView;
import com.pmdb.controller.dto.label.TagUsageResponse;
import com.pmdb.controller.mapper.LabelMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.model.enums.LabelKind;
import com.pmdb.service.LabelService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Tags, genres, studios and networks: {@code GET /api/tags|genres|studios|networks?q=&limit=} for autocomplete and filters
 * (hiding one is {@link FullAccessLabelController}, full mode only).
 */
@RestController
public class LabelController {

	private final LabelService labels;

	private final LabelMapper mapper;

	public LabelController(LabelService labels, LabelMapper mapper) {
		this.labels = labels;
		this.mapper = mapper;
	}

	@GetMapping("/api/tags")
	public List<LabelView> tags(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return mapper.toViews(ctx, labels.search(ctx, LabelKind.TAG, q, limit));
	}

	@GetMapping("/api/genres")
	public List<LabelView> genres(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return mapper.toViews(ctx, labels.search(ctx, LabelKind.GENRE, q, limit));
	}

	/**
	 * The Genres page: {@code GET /api/genres/browse?q=&sort=name|entries}, every genre the session can see that a live
	 * entry it can see carries, with the count of those entries; a plain list (no paging). Full mode's rows carry
	 * {@code hidden}. An unknown sort is 400 {@code sort}.
	 * <p>
	 * The path takes every method so that a wrong one answers like an unknown path (the bare 404 of
	 * {@link NoResourceFoundException}) and not with a 405 that names GET: the other controllers' 405 would be the only
	 * difference between this path and {@code PATCH /api/genres/{id}}, the full-only one. Only GET and HEAD are served.
	 */
	@RequestMapping("/api/genres/browse")
	public List<GenreUsageResponse> browseGenres(HttpServletRequest request, SessionContext ctx,
			@RequestParam(required = false) String q, @RequestParam(required = false) String sort) throws Exception {
		if (!HttpMethod.GET.matches(request.getMethod()) && !HttpMethod.HEAD.matches(request.getMethod())) {
			throw new NoResourceFoundException(HttpMethod.valueOf(request.getMethod()), request.getRequestURI(),
					request.getRequestURI());
		}
		return mapper.toGenreUsages(ctx, labels.browseGenres(ctx, mapper.toGenreBrowseQuery(q, sort)));
	}

	/**
	 * The Tags page: {@code GET /api/tags/browse?q=&sort=name|entries}, like {@link #browseGenres} for tags (same
	 * method handling: any method but GET and HEAD answers the bare 404 of an unknown path, like
	 * {@code PATCH /api/tags/{id}}, the full-only one).
	 */
	@RequestMapping("/api/tags/browse")
	public List<TagUsageResponse> browseTags(HttpServletRequest request, SessionContext ctx,
			@RequestParam(required = false) String q, @RequestParam(required = false) String sort) throws Exception {
		if (!HttpMethod.GET.matches(request.getMethod()) && !HttpMethod.HEAD.matches(request.getMethod())) {
			throw new NoResourceFoundException(HttpMethod.valueOf(request.getMethod()), request.getRequestURI(),
					request.getRequestURI());
		}
		return mapper.toTagUsages(ctx, labels.browseTags(ctx, mapper.toTagBrowseQuery(q, sort)));
	}

	/** Step 21: studios, like {@code /api/genres}. */
	@GetMapping("/api/studios")
	public List<LabelView> studios(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return mapper.toViews(ctx, labels.search(ctx, LabelKind.STUDIO, q, limit));
	}

	/**
	 * The Studios and Networks page: {@code GET /api/studios/browse?q=&sort=name|entries}, like {@link #browseGenres}
	 * for studios (same method handling: any method but GET and HEAD answers the bare 404 of an unknown path, like
	 * {@code PATCH /api/studios/{id}}, the full-only one).
	 */
	@RequestMapping("/api/studios/browse")
	public List<CompanyUsageResponse> browseStudios(HttpServletRequest request, SessionContext ctx,
			@RequestParam(required = false) String q, @RequestParam(required = false) String sort) throws Exception {
		requireRead(request);
		return mapper.toCompanyUsages(ctx, labels.browseStudios(ctx, mapper.toCompanyBrowseQuery(q, sort)));
	}

	/** The Studios and Networks page's networks: {@code GET /api/networks/browse}, like {@link #browseStudios}. */
	@RequestMapping("/api/networks/browse")
	public List<CompanyUsageResponse> browseNetworks(HttpServletRequest request, SessionContext ctx,
			@RequestParam(required = false) String q, @RequestParam(required = false) String sort) throws Exception {
		requireRead(request);
		return mapper.toCompanyUsages(ctx, labels.browseNetworks(ctx, mapper.toCompanyBrowseQuery(q, sort)));
	}

	private static void requireRead(HttpServletRequest request) throws NoResourceFoundException {
		if (!HttpMethod.GET.matches(request.getMethod()) && !HttpMethod.HEAD.matches(request.getMethod())) {
			throw new NoResourceFoundException(HttpMethod.valueOf(request.getMethod()), request.getRequestURI(),
					request.getRequestURI());
		}
	}

	/** Step 21: networks, like {@code /api/genres}. */
	@GetMapping("/api/networks")
	public List<LabelView> networks(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return mapper.toViews(ctx, labels.search(ctx, LabelKind.NETWORK, q, limit));
	}

}
