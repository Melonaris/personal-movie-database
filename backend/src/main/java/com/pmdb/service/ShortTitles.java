package com.pmdb.service;

import com.pmdb.model.properties.YouTubeProperties;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The titles of YouTube shorts (step 30, plan.md → Feature 22 "Titles", D4): read once while adding, from YouTube's
 * oEmbed address (no key, no cookies), {@code <oembedUrl>?format=json&url=https://www.youtube.com/watch?v=<key>}, the
 * URL built from a checked key only. All titles of one add are asked for at the same time; each request has
 * {@link YouTubeProperties#timeout()}, and the whole call waits at most {@link YouTubeProperties#budget()}. Any failure
 * (a timeout, an error status, a body without a title) leaves that title empty and never blocks the add. Instagram has
 * no title (Meta's oEmbed has none, and its terms forbid taking the caption), so its keys are never asked for.
 */
@Service
public class ShortTitles {

	/** The longest title kept ({@code entry_short} CHECK); a longer one is cut. */
	public static final int MAX_TITLE = 300;

	private static final Logger log = LoggerFactory.getLogger(ShortTitles.class);

	private final YouTubeProperties properties;

	private final JsonMapper json;

	private final HttpClient http;

	public ShortTitles(YouTubeProperties properties, JsonMapper json) {
		this.properties = properties;
		this.json = json;
		this.http = HttpClient.newBuilder()
			.connectTimeout(properties.timeout())
			.followRedirects(HttpClient.Redirect.NEVER)
			.build();
	}

	/** The titles found for the YouTube keys among {@code keys} (other keys are left out; a failed one too). */
	public Map<String, String> of(Collection<String> keys) {
		Map<String, CompletableFuture<String>> asked = new LinkedHashMap<>();
		for (String key : keys) {
			if (TrailerLinks.isYouTubeKey(key) && !asked.containsKey(key)) {
				asked.put(key, ask(key));
			}
		}
		Map<String, String> titles = new LinkedHashMap<>();
		if (asked.isEmpty()) {
			return titles;
		}
		try {
			CompletableFuture.allOf(asked.values().toArray(CompletableFuture[]::new))
				.get(properties.budget().toMillis(), TimeUnit.MILLISECONDS);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		catch (Exception e) {
			// the budget ran out or one failed: take what arrived
		}
		asked.forEach((key, future) -> {
			String title = future.getNow(null);
			if (title != null) {
				titles.put(key, title);
			}
			else {
				future.cancel(true);
			}
		});
		return titles;
	}

	private CompletableFuture<String> ask(String key) {
		String video = "https://www.youtube.com/watch?v=" + key;
		URI uri = URI.create(properties.oembedUrl() + "?format=json&url="
				+ URLEncoder.encode(video, StandardCharsets.UTF_8));
		HttpRequest request = HttpRequest.newBuilder(uri).timeout(properties.timeout()).GET().build();
		return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
			.thenApply(this::title)
			.exceptionally(e -> {
				// never the key or the URL: a hidden entry's short is asked for too
				log.debug("A YouTube title could not be read: {}", e.getClass().getSimpleName());
				return null;
			});
	}

	private String title(HttpResponse<String> response) {
		if (response.statusCode() != 200) {
			return null;
		}
		JsonNode node = json.readTree(response.body());
		JsonNode title = node == null ? null : node.get("title");
		return title != null && title.isString() ? clean(title.asString()) : null;
	}

	/** Without control characters, stripped, cut to {@link #MAX_TITLE}; blank is no title. */
	static String clean(String raw) {
		String s = raw.replaceAll("\\p{Cntrl}", " ").strip();
		if (s.isEmpty()) {
			return null;
		}
		if (s.length() > MAX_TITLE) {
			int end = MAX_TITLE;
			if (Character.isHighSurrogate(s.charAt(end - 1))) {
				end--;
			}
			s = s.substring(0, end).strip();
		}
		return s;
	}

}
