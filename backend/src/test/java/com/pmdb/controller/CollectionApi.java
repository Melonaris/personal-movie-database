package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Small helper for calling the collection API in tests (step 28). */
public class CollectionApi {

	private static final ObjectMapper JSON = JsonMapper.builder().build();

	private final EntryApi api;

	public CollectionApi(MockMvc mvc) {
		this.api = new EntryApi(mvc);
	}

	/** A create or edit body: {@code body().with("name", "Marvel").with("entryIds", List.of(id)).json()}. */
	public static Body body() {
		return new Body();
	}

	/** A create body with a name and first member entries. */
	public static Body named(String name, UUID... entryIds) {
		Body body = body().with("name", name);
		return entryIds.length == 0 ? body : body.with("entryIds", List.of(entryIds));
	}

	public static final class Body {

		private final Map<String, Object> properties = new LinkedHashMap<>();

		public Body with(String key, Object value) {
			properties.put(key, value);
			return this;
		}

		public Body parents(UUID... ids) {
			return with("parentIds", List.of(ids));
		}

		public Body children(UUID... ids) {
			return with("childIds", List.of(ids));
		}

		public String json() {
			return JSON.writeValueAsString(properties);
		}

	}

	public MockHttpServletResponse create(Cookie session, Body body) throws Exception {
		return api.send(session, HttpMethod.POST, "/api/collections", body.json());
	}

	/** Creates and returns the new id; fails unless the create answers 201. */
	public UUID createId(Cookie session, Body body) throws Exception {
		MockHttpServletResponse r = create(session, body);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
		return UUID.fromString(EntryApi.read(r).get("id").asString());
	}

	public MockHttpServletResponse update(Cookie session, UUID id, Body body) throws Exception {
		return api.send(session, HttpMethod.PATCH, "/api/collections/" + id, body.json());
	}

	public MockHttpServletResponse addChild(Cookie session, UUID parent, UUID child) throws Exception {
		return api.send(session, HttpMethod.PUT, "/api/collections/" + parent + "/children/" + child, null);
	}

	public MockHttpServletResponse removeChild(Cookie session, UUID parent, UUID child) throws Exception {
		return api.send(session, HttpMethod.DELETE, "/api/collections/" + parent + "/children/" + child, null);
	}

	public MockHttpServletResponse delete(Cookie session, UUID id) throws Exception {
		return api.send(session, HttpMethod.DELETE, "/api/collections/" + id, null);
	}

	public MockHttpServletResponse addEntry(Cookie session, UUID collection, UUID entry) throws Exception {
		return api.send(session, HttpMethod.PUT, "/api/collections/" + collection + "/entries/" + entry, null);
	}

	public MockHttpServletResponse removeEntry(Cookie session, UUID collection, UUID entry) throws Exception {
		return api.send(session, HttpMethod.DELETE, "/api/collections/" + collection + "/entries/" + entry, null);
	}

	/** {@code POST .../entries} with {@code {"entryIds": [...]}} (a null list sends {@code {}}). */
	public MockHttpServletResponse addEntries(Cookie session, UUID collection, List<?> entryIds) throws Exception {
		Body body = body();
		if (entryIds != null) {
			body.with("entryIds", entryIds);
		}
		return api.send(session, HttpMethod.POST, "/api/collections/" + collection + "/entries", body.json());
	}

	/** {@code GET .../entries} with an optional query string ({@code "type=MOVIE&size=2"}). */
	public MockHttpServletResponse entries(Cookie session, UUID collection, String query) throws Exception {
		return api.get(session, "/api/collections/" + collection + "/entries" + (query.isEmpty() ? "" : "?" + query));
	}

	/** The titles of {@code GET .../entries}' page (must answer 200). */
	public List<String> entryTitles(Cookie session, UUID collection, String query) throws Exception {
		List<String> titles = new ArrayList<>();
		EntryApi.ok(entries(session, collection, query)).get("items").forEach(i -> titles.add(i.get("title").asString()));
		return titles;
	}

	/** {@code GET /api/entries/{id}/collections}. */
	public MockHttpServletResponse ofEntry(Cookie session, UUID entry) throws Exception {
		return api.get(session, "/api/entries/" + entry + "/collections");
	}

	/** The names of an entry's collections (must answer 200). */
	public List<String> namesOfEntry(Cookie session, UUID entry) throws Exception {
		List<String> names = new ArrayList<>();
		EntryApi.ok(ofEntry(session, entry)).forEach(c -> names.add(c.get("name").asString()));
		return names;
	}

	public MockHttpServletResponse get(Cookie session, UUID id) throws Exception {
		return api.get(session, "/api/collections/" + id);
	}

	/** {@code GET /api/collections} (must answer 200). */
	public JsonNode list(Cookie session) throws Exception {
		return EntryApi.ok(api.get(session, "/api/collections"));
	}

	/** The collection of the list with this id, or null when the session doesn't see it. */
	public JsonNode listed(Cookie session, UUID id) throws Exception {
		for (JsonNode c : list(session)) {
			if (c.get("id").asString().equals(id.toString())) {
				return c;
			}
		}
		return null;
	}

	/** The names of the list, in its order. */
	public List<String> names(Cookie session) throws Exception {
		List<String> names = new ArrayList<>();
		list(session).forEach(c -> names.add(c.get("name").asString()));
		return names;
	}

	/** A list of ids as strings (for comparing with JSON arrays). */
	public static List<String> ids(JsonNode array) {
		List<String> ids = new ArrayList<>();
		array.forEach(n -> ids.add(n.asString()));
		return ids;
	}

	public static List<String> strings(UUID... ids) {
		List<String> result = new ArrayList<>();
		for (UUID id : ids) {
			result.add(id.toString());
		}
		return result;
	}

}
