package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** Small helper for calling the entry API in tests. */
public class EntryApi {

	private static final ObjectMapper JSON = JsonMapper.builder().build();

	private final MockMvc mvc;

	public EntryApi(MockMvc mvc) {
		this.mvc = mvc;
	}

	/** A request body builder: {@code body().known("title", "Heat").unknown("description").json()}. */
	public static Body body() {
		return new Body();
	}

	/** A movie body with every field that needs input answered, so it can be created. */
	public static Body movie(String title) {
		return body().known("type", "MOVIE")
			.known("title", title)
			.known("status", "WATCHED")
			.unknown("originalTitle")
			.unknown("releaseDate")
			.unknown("description")
			.unknown("runtimeMinutes")
			.unknown("rating");
	}

	/** A series body with every field that needs input answered. */
	public static Body series(String title) {
		return body().known("type", "SERIES")
			.known("title", title)
			.known("status", "WANT_TO_WATCH")
			.unknown("originalTitle")
			.unknown("releaseDate")
			.unknown("description")
			.unknown("seriesStatus")
			.unknown("rating");
	}

	/**
	 * Builds an {@code EntryRequest} body in terms of field keys: {@code known} sets the property (field keys
	 * {@code tag} / {@code genre} are the properties {@code tags} / {@code genres}), {@code unknown} adds the key to
	 * {@code unknownFields}, {@code missing} sends the property as null (clears it).
	 */
	public static final class Body {

		private final Map<String, Object> properties = new LinkedHashMap<>();

		private final java.util.Set<String> unknownFields = new java.util.LinkedHashSet<>();

		private final Map<String, Object> extra = new LinkedHashMap<>();

		static String property(String key) {
			return switch (key) {
				case "tag" -> "tags";
				case "genre" -> "genres";
				case "studio" -> "studios";
				case "network" -> "networks";
				case "director" -> "directors";
				case "creator" -> "creators";
				default -> key;
			};
		}

		public Body known(String key, Object value) {
			unknownFields.remove(key);
			properties.put(property(key), value);
			return this;
		}

		public Body unknown(String key) {
			properties.remove(property(key));
			unknownFields.add(key);
			return this;
		}

		public Body missing(String key) {
			unknownFields.remove(key);
			properties.put(property(key), null);
			return this;
		}

		public Body without(String key) {
			unknownFields.remove(key);
			properties.remove(property(key));
			return this;
		}

		/** A top-level property that is no field key, e.g. {@code hidden} or an unknown one. */
		public Body with(String key, Object value) {
			extra.put(key, value);
			return this;
		}

		public String json() {
			Map<String, Object> root = new LinkedHashMap<>(properties);
			if (!unknownFields.isEmpty()) {
				root.put("unknownFields", unknownFields);
			}
			root.putAll(extra);
			return JSON.writeValueAsString(root);
		}

	}

	public MockHttpServletResponse create(Cookie session, Body body) throws Exception {
		return mvc.perform(MockMvcRequestBuilders.post("/api/entries").cookie(session).contentType(MediaType.APPLICATION_JSON).content(body.json()))
			.andReturn()
			.getResponse();
	}

	/** Creates and returns the new id; fails if the create is rejected. */
	public UUID createId(Cookie session, Body body) throws Exception {
		MockHttpServletResponse r = create(session, body);
		if (r.getStatus() != 201) {
			throw new IllegalStateException("create failed: " + r.getStatus() + " " + r.getContentAsString());
		}
		return UUID.fromString(read(r).get("id").asString());
	}

	public MockHttpServletResponse get(Cookie session, String url) throws Exception {
		return mvc.perform(MockMvcRequestBuilders.get(url).cookie(session))
			.andReturn()
			.getResponse();
	}

	public MockHttpServletResponse entry(Cookie session, UUID id) throws Exception {
		return mvc.perform(MockMvcRequestBuilders.get("/api/entries/" + id).cookie(session)).andReturn().getResponse();
	}

	public MockHttpServletResponse update(Cookie session, UUID id, Body body) throws Exception {
		return mvc
			.perform(MockMvcRequestBuilders.patch("/api/entries/" + id).cookie(session).contentType(MediaType.APPLICATION_JSON).content(body.json()))
			.andReturn()
			.getResponse();
	}

	public MockHttpServletResponse delete(Cookie session, String url) throws Exception {
		return mvc.perform(MockMvcRequestBuilders.delete(url).cookie(session))
			.andReturn()
			.getResponse();
	}

	public MockHttpServletResponse post(Cookie session, String url) throws Exception {
		return mvc.perform(MockMvcRequestBuilders.post(url).cookie(session))
			.andReturn()
			.getResponse();
	}

	/** Any request with an optional session (null = none) and an optional JSON body (null = no body). */
	public MockHttpServletResponse send(Cookie session, org.springframework.http.HttpMethod method, String url,
			String json) throws Exception {
		var builder = MockMvcRequestBuilders.request(method, url);
		if (session != null) {
			builder.cookie(session);
		}
		if (json != null) {
			builder.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return mvc.perform(builder).andReturn().getResponse();
	}

	public static JsonNode read(MockHttpServletResponse response) throws Exception {
		return JSON.readTree(response.getContentAsString());
	}

	/** The body of a 200 response (fails with the body as message otherwise). */
	public static JsonNode ok(MockHttpServletResponse response) throws Exception {
		assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
		return read(response);
	}

	/**
	 * The add flow end to end: the preview of a TMDB title (as {@code session} sees it) becomes a create request (genres
	 * as {@code tmdbGenreIds}, the first studio and network as {@code tmdbStudioIds} / {@code tmdbNetworkIds}, the
	 * computed counts dropped, status {@code WANT_TO_WATCH}, {@code rating} unknown); the
	 * overrides (e.g. {@code status}, {@code hidden}) replace properties of it. Returns the created entry; fails unless
	 * the create answers 201.
	 */
	public JsonNode createFromPreview(Cookie session, String type, int tmdbId, Map<String, Object> overrides)
			throws Exception {
		ObjectNode request = (ObjectNode) ok(get(session, "/api/tmdb/preview?type=" + type + "&tmdbId=" + tmdbId));
		request.remove("seasonCount");
		request.remove("totalEpisodes");
		ArrayNode ids = JsonNodeFactory.instance.arrayNode();
		request.get("genres").forEach(g -> ids.add(g.get("tmdbGenreId").asInt()));
		request.remove("genres");
		// the preview ticks the first composer by default (step 15); an override of composer replaces it
		JsonNode composers = request.remove("composers");
		if (composers != null && !composers.isEmpty() && !overrides.containsKey("composer")) {
			request.put("tmdbComposerId", composers.get(0).get("tmdbPersonId").asInt());
		}
		// step 20: the preview ticks at most the first two directors (movies) or creators (series)
		for (String[] list : new String[][] { { "directors", "tmdbDirectorIds" }, { "creators", "tmdbCreatorIds" } }) {
			JsonNode candidates = request.remove(list[0]);
			if (candidates != null && !candidates.isEmpty() && !overrides.containsKey(list[0])) {
				ArrayNode ticked = JsonNodeFactory.instance.arrayNode();
				for (int i = 0; i < Math.min(2, candidates.size()); i++) {
					ticked.add(candidates.get(i).get("tmdbPersonId").asInt());
				}
				request.set(list[1], ticked);
			}
		}
		// step 21: the preview ticks only the first studio and the first network
		for (String[] list : new String[][] { { "studios", "tmdbStudioIds" }, { "networks", "tmdbNetworkIds" } }) {
			JsonNode candidates = request.remove(list[0]);
			if (candidates != null && !candidates.isEmpty() && !overrides.containsKey(list[0])) {
				request.set(list[1], JsonNodeFactory.instance.arrayNode().add(candidates.get(0).get("tmdbId").asInt()));
			}
		}
		request.set("tmdbGenreIds", ids);
		request.put("status", "WANT_TO_WATCH");
		request.set("unknownFields", JsonNodeFactory.instance.arrayNode().add("rating"));
		overrides.forEach((key, value) -> request.set(key, JSON.valueToTree(value)));
		MockHttpServletResponse created = mvc
			.perform(MockMvcRequestBuilders.post("/api/entries")
				.cookie(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content(request.toString()))
			.andReturn()
			.getResponse();
		assertThat(created.getStatus()).as(created.getContentAsString()).isEqualTo(201);
		return read(created);
	}

	/**
	 * Everything a client sees of a response: the status, every header (sorted by name) and the body. Two answers that
	 * must not be told apart (e.g. an id normal mode may not know and one that doesn't exist) compare equal.
	 */
	public static List<String> whole(MockHttpServletResponse response) throws Exception {
		List<String> result = new ArrayList<>();
		result.add("status " + response.getStatus());
		for (String name : response.getHeaderNames().stream().sorted().toList()) {
			result.add(name + ": " + response.getHeaders(name));
		}
		result.add(response.getContentAsString());
		return result;
	}

}
