package com.pmdb.fields;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pmdb.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

/** GET /api/fields. Security is Spring's default until step 3, hence the mock user. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser
class FieldControllerTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	FieldController controller;

	@Test
	void returnsTheRegistry() throws Exception {
		mvc.perform(get("/api/fields"))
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
			.andExpect(jsonPath("$[?(@.key == 'lastWatched')].readOnly").value(contains(true)));
	}

	@Test
	void normalModeLeavesOutTheHiddenFieldWithoutATrace() throws Exception {
		String body = mvc.perform(get("/api/fields"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].key").value(not(hasItem("hidden"))))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(body).doesNotContainIgnoringCase("hidden").doesNotContainIgnoringCase("fullAccess");
	}

	@Test
	void fullModeListIncludesTheHiddenField() {
		assertThat(controller.list(true)).extracting(FieldDto::key).contains("hidden");
		assertThat(controller.list(false)).extracting(FieldDto::key).doesNotContain("hidden");
	}

}
