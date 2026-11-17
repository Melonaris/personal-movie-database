package com.pmdb.entry;

import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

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
			.unknown("runtimeMinutes");
	}

	/** A series body with every field that needs input answered. */
	public static Body series(String title) {
		return body().known("type", "SERIES")
			.known("title", title)
			.known("status", "WANT_TO_WATCH")
			.unknown("originalTitle")
			.unknown("releaseDate")
			.unknown("description")
			.unknown("seriesStatus");
	}

	public static final class Body {

		private final Map<String, Object> fields = new LinkedHashMap<>();

		private final Map<String, Object> extra = new LinkedHashMap<>();

		public Body known(String key, Object value) {
			fields.put(key, Map.of("state", "KNOWN", "value", value));
			return this;
		}

		public Body unknown(String key) {
			fields.put(key, Map.of("state", "UNKNOWN"));
			return this;
		}

		public Body missing(String key) {
			fields.put(key, Map.of("state", "MISSING"));
			return this;
		}

		public Body without(String key) {
			fields.remove(key);
			return this;
		}

		/** A top-level property next to {@code fields}, e.g. {@code hidden}. */
		public Body with(String key, Object value) {
			extra.put(key, value);
			return this;
		}

		public String json() {
			Map<String, Object> root = new LinkedHashMap<>();
			root.put("fields", fields);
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

	public static JsonNode read(MockHttpServletResponse response) throws Exception {
		return JSON.readTree(response.getContentAsString());
	}

}
