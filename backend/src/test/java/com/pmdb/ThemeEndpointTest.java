package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.pmdb.model.properties.ThemeProperties;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/** {@code /_sso/theme.css}: the hue of {@code APP_THEME_HUE} without a session, 404 without one. */
class ThemeEndpointTest {

	@Nested
	@Import(TestcontainersConfiguration.class)
	@SpringBootTest(properties = "APP_THEME_HUE=10")
	@AutoConfigureMockMvc
	class WithAHue {

		@Autowired
		MockMvc mvc;

		@Test
		void servesTheVariableWithoutASession() throws Exception {
			MockHttpServletResponse r = mvc.perform(get("/_sso/theme.css")).andReturn().getResponse();
			assertThat(r.getStatus()).isEqualTo(200);
			assertThat(r.getContentType()).startsWith("text/css");
			assertThat(r.getHeader("Cache-Control")).isEqualTo("no-store");
			assertThat(r.getContentAsString()).isEqualTo(":root { --hue: 10; }\n");
		}

	}

	@Nested
	@Import(TestcontainersConfiguration.class)
	@SpringBootTest(properties = "APP_THEME_HUE=")
	@AutoConfigureMockMvc
	class WithoutAHue {

		@Autowired
		MockMvc mvc;

		@Test
		void isNotFound() throws Exception {
			assertThat(mvc.perform(get("/_sso/theme.css")).andReturn().getResponse().getStatus()).isEqualTo(404);
		}

	}

	@Test
	void takesANumberFrom0To360Only() {
		for (String good : List.of("", "  ", "0", "10", "200.5", "360")) {
			assertThat(new ThemeProperties(good).hue()).isEqualTo(good.strip());
		}
		for (String bad : List.of("-1", "361", "red", "10deg", "1e2", "NaN", "10; }")) {
			assertThatThrownBy(() -> new ThemeProperties(bad)).as(bad).hasMessageContaining("APP_THEME_HUE");
		}
	}

}
