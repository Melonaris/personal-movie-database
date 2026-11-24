package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.controller.dto.field.FieldResponse;
import com.pmdb.model.SessionContext;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** GET /api/fields, called with real session cookies. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class FieldControllerTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	FieldController controller;

	@Test
	void needsASession() throws Exception {
		mvc.perform(get("/api/fields")).andExpect(status().isUnauthorized());
	}

	@Test
	void returnsTheRegistry() throws Exception {
		mvc.perform(get("/api/fields").cookie(AuthTestSupport.normal(mvc)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].key").value("type"))
			.andExpect(jsonPath("$[?(@.key == 'releaseDate')].type").value(contains("DATE")))
			.andExpect(jsonPath("$[?(@.key == 'releaseDate')].widget").value(contains("date")))
			.andExpect(jsonPath("$[?(@.key == 'releaseDate')].unknownDisplay").value(contains("–")))
			.andExpect(jsonPath("$[?(@.key == 'releaseDate')].supportsUnknown").value(contains(true)))
			.andExpect(jsonPath("$[?(@.key == 'releaseDate')].needsInput").value(contains(true)))
			.andExpect(jsonPath("$[?(@.key == 'releaseDate')].operators[*]").value(hasItem("IS_UNKNOWN")))
			.andExpect(jsonPath("$[?(@.key == 'runtimeMinutes')].min").value(contains(1)))
			.andExpect(jsonPath("$[?(@.key == 'runtimeMinutes')].appliesTo").value(contains("MOVIE")))
			.andExpect(jsonPath("$[?(@.key == 'status')].options[*].value").value(contains("WANT_TO_WATCH", "WATCHED")))
			.andExpect(jsonPath("$[?(@.key == 'status')].options[*].label").value(contains("Want to watch", "Watched")))
			.andExpect(jsonPath("$[?(@.key == 'tag')].needsInput").value(contains(false)))
			.andExpect(jsonPath("$[?(@.key == 'lastWatched')].type").value(contains("COMPUTED")))
			.andExpect(jsonPath("$[?(@.key == 'lastWatched')].valueType").value(contains("DATE")))
			.andExpect(jsonPath("$[?(@.key == 'lastWatched')].readOnly").value(contains(true)))
			.andExpect(jsonPath("$[?(@.key == 'releaseDate')].sortable").value(contains(true)))
			.andExpect(jsonPath("$[?(@.key == 'description')].sortable").value(contains(false)))
			.andExpect(jsonPath("$[?(@.key == 'tag')].sortable").value(contains(false)))
			.andExpect(jsonPath("$[?(@.key == 'lastWatched')].sortable").value(contains(false)))
			// step 21: studios and networks, label fields like genres
			.andExpect(jsonPath("$[?(@.key == 'studio')].type").value(contains("MULTI")))
			.andExpect(jsonPath("$[?(@.key == 'studio')].label").value(contains("Studio")))
			.andExpect(jsonPath("$[?(@.key == 'studio')].appliesTo").value(contains("ALL")))
			.andExpect(jsonPath("$[?(@.key == 'studio')].needsInput").value(contains(false)))
			.andExpect(jsonPath("$[?(@.key == 'studio')].supportsUnknown").value(contains(false)))
			.andExpect(jsonPath("$[?(@.key == 'studio')].sortable").value(contains(false)))
			.andExpect(jsonPath("$[?(@.key == 'network')].label").value(contains("Network")))
			.andExpect(jsonPath("$[?(@.key == 'network')].appliesTo").value(contains("SERIES")))
			.andExpect(jsonPath("$[?(@.key == 'network')].operators[*]").value(hasItem("IS_MISSING")));
	}

	@Test
	void normalModeLeavesOutTheHiddenFieldWithoutATrace() throws Exception {
		String body = mvc.perform(get("/api/fields").cookie(AuthTestSupport.normal(mvc)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].key").value(not(hasItem("hidden"))))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(body).doesNotContainIgnoringCase("hidden").doesNotContainIgnoringCase("fullAccess");
	}

	@Test
	void fullModeListIncludesTheHiddenField() throws Exception {
		Cookie full = AuthTestSupport.full(mvc);
		mvc.perform(get("/api/fields").cookie(full))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].key").value(hasItem("hidden")))
			.andExpect(jsonPath("$[?(@.key == 'hidden')].type").value(contains("BOOLEAN")));
		assertThat(controller.fields(SessionContext.FULL)).extracting(FieldResponse::key).contains("hidden");
		assertThat(controller.fields(SessionContext.NORMAL)).extracting(FieldResponse::key).doesNotContain("hidden");
	}

}
