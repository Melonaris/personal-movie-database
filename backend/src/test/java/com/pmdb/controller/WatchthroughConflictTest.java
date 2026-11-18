package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.repository.WatchthroughRepository;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Failures the services don't foresee still answer in the one error format: a database constraint (two concurrent
 * "start watchthrough" requests hitting {@code watchthrough_one_in_progress_idx}) is a 400 that never names the
 * constraint, anything else a bare 500 that is only logged server-side. The repository is a mock that throws.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class WatchthroughConflictTest {

	static final String BODY_MARKER = "zzbodymarker";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@MockitoBean
	WatchthroughRepository watchthroughs;

	EntryApi api;

	Cookie normal;

	@BeforeEach
	void setUp() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
	}

	@AfterEach
	void tearDown() {
		TestData.wipe(jdbc);
	}

	private MockHttpServletResponse start(UUID entry) throws Exception {
		return api.send(normal, HttpMethod.POST, "/api/entries/" + entry + "/watchthroughs",
				"{\"startedOn\":\"2026-01-01\",\"note\":\"" + BODY_MARKER + "\"}");
	}

	@Test
	void aConstraintViolationIsA400InTheErrorFormatWithoutTheConstraintName() throws Exception {
		UUID entry = api.createId(normal, series("Lost"));
		when(watchthroughs.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException(
				"duplicate key value violates unique constraint \"watchthrough_one_in_progress_idx\""));
		MockHttpServletResponse r = start(entry);
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").propertyNames()).containsExactly("request");
		assertThat(read(r).at("/errors/request").asString())
			.isEqualTo("The change conflicts with another change; reload and try again");
		assertThat(r.getContentAsString()).doesNotContain("watchthrough_one_in_progress_idx");
	}

	@Test
	void anUnexpectedFailureIsABare500LoggedWithoutTheRequestBody(CapturedOutput output) throws Exception {
		UUID entry = api.createId(normal, series("Lost"));
		when(watchthroughs.saveAndFlush(any())).thenThrow(new IllegalStateException("boom"));
		MockHttpServletResponse r = start(entry);
		assertThat(r.getStatus()).isEqualTo(500);
		assertThat(r.getContentAsString()).isEmpty();
		assertThat(r.getErrorMessage()).isNull();
		assertThat(output.getOut() + output.getErr()).contains("IllegalStateException").doesNotContain(BODY_MARKER);
	}

}
