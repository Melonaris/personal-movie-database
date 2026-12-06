package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

/**
 * GET /api/changelog with real session cookies, on the test classpath's stand-ins for CHANGELOG.md and
 * CHANGELOG.full.md (src/test/resources/changelog/; every full-only entry carries "zzsecret").
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ChangelogControllerTest {

	/** The test CHANGELOG.md's released versions, as normal mode gets them. */
	private static final String NORMAL_ANSWER = """
			[{"version":"1.10.0","date":"2026-12-01","sections":[
			  {"title":"Added","items":["The changelog page with a second line"]}]},
			 {"version":"1.9.2","date":"2026-11-20","sections":[
			  {"title":"Fixed","items":["A test fix"]}]}]
			""";

	@Autowired
	MockMvc mvc;

	@Test
	void needsASession() throws Exception {
		mvc.perform(get("/api/changelog")).andExpect(status().isUnauthorized());
	}

	@Test
	void normalModeGetsOnlyChangelogMdWithoutATrace() throws Exception {
		String body = mvc.perform(get("/api/changelog").cookie(AuthTestSupport.normal(mvc)))
			.andExpect(status().isOk())
			// exactly the normal file, and no other property
			.andExpect(content().json(NORMAL_ANSWER, JsonCompareMode.STRICT))
			.andReturn()
			.getResponse()
			.getContentAsString();

		// no full-only entry, section or version
		assertThat(body).doesNotContain("zzsecret").doesNotContainIgnoringCase("hidden").doesNotContain("1.9.3");
	}

	@Test
	void fullModeGetsBothFilesMergedPerVersion() throws Exception {
		mvc.perform(get("/api/changelog").cookie(AuthTestSupport.full(mvc)))
			.andExpect(status().isOk())
			.andExpect(content().json("""
				[{"version":"1.10.0","date":"2026-12-01","sections":[
				  {"title":"Added","items":["The changelog page with a second line","zzsecret entry of a released version"]},
				  {"title":"Fixed","items":["zzsecret fix in a section the version otherwise lacks"]}]},
				 {"version":"1.9.3","date":"2026-11-25","sections":[
				  {"title":"Changed","items":["zzsecret version only the full file has"]}]},
				 {"version":"1.9.2","date":"2026-11-20","sections":[
				  {"title":"Fixed","items":["A test fix"]}]}]
				""", JsonCompareMode.STRICT));
	}

}
