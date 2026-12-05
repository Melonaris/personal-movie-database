package com.pmdb;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** {@code /version.json} names the container's APP_VERSION, without a session. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "APP_VERSION=9.8.7")
@AutoConfigureMockMvc
class VersionEndpointTest {

	@Autowired
	MockMvc mvc;

	@Test
	void namesTheVersionWithoutASession() throws Exception {
		mvc.perform(get("/version.json"))
			.andExpect(status().isOk())
			.andExpect(content().json("{\"version\":\"9.8.7\"}"));
	}

}
