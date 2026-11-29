package com.pmdb.service;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import com.pmdb.model.properties.YouTubeProperties;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * The YouTube titles of shorts (step 30, plan.md → Feature 22 "Titles"): read from oEmbed with the URL built from the
 * key; a failure, a timeout or the spent time budget leaves a title empty and never fails.
 */
class ShortTitlesTest {

	static WireMockServer server;

	@BeforeAll
	static void start() {
		server = new WireMockServer(options().dynamicPort());
		server.start();
	}

	@AfterAll
	static void stop() {
		server.stop();
	}

	@BeforeEach
	void reset() {
		server.resetAll();
	}

	private ShortTitles titles(Duration timeout, Duration budget) {
		return new ShortTitles(new YouTubeProperties(server.baseUrl() + "/oembed", timeout, budget),
				JsonMapper.builder().build());
	}

	private static void title(String key, String body) {
		server.stubFor(get(urlPathEqualTo("/oembed"))
			.withQueryParam("format", equalTo("json"))
			.withQueryParam("url", equalTo("https://www.youtube.com/watch?v=" + key))
			.willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(body)));
	}

	@Test
	void readsTheTitlesOfYouTubeKeysOnlyWithTheUrlBuiltFromTheKey() {
		title("xizCjjwdhIw", "{\"title\":\"  Puppies\\nplaying \",\"author_name\":\"x\"}");
		title("auQMz7wBCM0", "{\"title\":\"Second\"}");
		Map<String, String> found = titles(Duration.ofSeconds(2), Duration.ofSeconds(4))
			.of(List.of("xizCjjwdhIw", "not a key", "auQMz7wBCM0", "xizCjjwdhIw"));
		assertThat(found).containsExactly(Map.entry("xizCjjwdhIw", "Puppies playing"), Map.entry("auQMz7wBCM0", "Second"));
		// one request per key, none for a value that is no YouTube key
		assertThat(server.getAllServeEvents()).hasSize(2);
		server.verify(1, getRequestedFor(urlPathEqualTo("/oembed")).withQueryParam("url",
				equalTo("https://www.youtube.com/watch?v=xizCjjwdhIw")));
	}

	@Test
	void anErrorAFaultOrABodyWithoutATitleLeavesTheTitleEmpty() {
		server.stubFor(get(urlPathEqualTo("/oembed")).willReturn(aResponse().withStatus(404)));
		title("aaaaaaaaaaa", "{\"title\":\"ok\"}");
		title("bbbbbbbbbbb", "{\"author_name\":\"no title\"}");
		title("ccccccccccc", "not json");
		title("ddddddddddd", "{\"title\":\"   \"}");
		title("eeeeeeeeeee", "{\"title\":42}");
		server.stubFor(get(urlPathEqualTo("/oembed"))
			.withQueryParam("url", equalTo("https://www.youtube.com/watch?v=fffffffffff"))
			.willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
		Map<String, String> found = titles(Duration.ofSeconds(2), Duration.ofSeconds(4)).of(List.of("aaaaaaaaaaa",
				"bbbbbbbbbbb", "ccccccccccc", "ddddddddddd", "eeeeeeeeeee", "fffffffffff", "ggggggggggg"));
		assertThat(found).containsExactly(Map.entry("aaaaaaaaaaa", "ok"));
	}

	@Test
	void aSlowAnswerIsCutByTheRequestTimeout() {
		title("aaaaaaaaaaa", "{\"title\":\"fast\"}");
		server.stubFor(get(urlPathEqualTo("/oembed"))
			.withQueryParam("url", equalTo("https://www.youtube.com/watch?v=bbbbbbbbbbb"))
			.willReturn(aResponse().withStatus(200).withBody("{\"title\":\"slow\"}").withFixedDelay(3000)));
		long start = System.nanoTime();
		Map<String, String> found = titles(Duration.ofMillis(500), Duration.ofSeconds(5))
			.of(List.of("aaaaaaaaaaa", "bbbbbbbbbbb"));
		assertThat(found).containsExactly(Map.entry("aaaaaaaaaaa", "fast"));
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(2500));
	}

	@Test
	void theWholeCallWaitsNoLongerThanItsBudget() {
		for (String key : List.of("aaaaaaaaaaa", "bbbbbbbbbbb", "ccccccccccc")) {
			server.stubFor(get(urlPathEqualTo("/oembed"))
				.withQueryParam("url", equalTo("https://www.youtube.com/watch?v=" + key))
				.willReturn(aResponse().withStatus(200).withBody("{\"title\":\"late\"}").withFixedDelay(2000)));
		}
		title("ddddddddddd", "{\"title\":\"in time\"}");
		long start = System.nanoTime();
		Map<String, String> found = titles(Duration.ofSeconds(5), Duration.ofMillis(700))
			.of(List.of("aaaaaaaaaaa", "bbbbbbbbbbb", "ccccccccccc", "ddddddddddd"));
		assertThat(found).containsExactly(Map.entry("ddddddddddd", "in time"));
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1800));
	}

	@Test
	void anUnreachableServerIsNoTitle() {
		ShortTitles none = new ShortTitles(
				new YouTubeProperties("http://localhost:1/oembed", Duration.ofSeconds(1), Duration.ofSeconds(2)),
				JsonMapper.builder().build());
		assertThat(none.of(List.of("xizCjjwdhIw"))).isEmpty();
		assertThat(none.of(List.of())).isEmpty();
	}

	@Test
	void aTitleIsCleanedAndCut() {
		assertThat(ShortTitles.clean("\ta\u0000b \n")).isEqualTo("a b");
		assertThat(ShortTitles.clean(" \n ")).isNull();
		assertThat(ShortTitles.clean("x".repeat(400))).hasSize(ShortTitles.MAX_TITLE);
		assertThat(ShortTitles.clean("x".repeat(299) + "😀")).hasSize(299);
	}

}
