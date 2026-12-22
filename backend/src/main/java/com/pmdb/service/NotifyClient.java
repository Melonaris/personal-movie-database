package com.pmdb.service;

import com.pmdb.model.EpisodeMessage;
import com.pmdb.model.properties.NotifyProperties;
import java.net.http.HttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * The user's notification service (step 35): one {@code POST} per message, taken only when it answers 201. Never logs a
 * message, the key or an exception's text (it may contain them); the callers count what failed.
 */
@Service
public class NotifyClient {

	private static final Logger log = LoggerFactory.getLogger(NotifyClient.class);

	private final NotifyProperties properties;

	private final RestClient http;

	public NotifyClient(NotifyProperties properties, RestClient.Builder builder) {
		this.properties = properties;
		// redirects are not followed: a login page in front of the service must not count as "sent"
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
			.connectTimeout(properties.connectTimeout())
			.followRedirects(HttpClient.Redirect.NEVER)
			// plain HTTP inside the network: the default's upgrade to HTTP/2 can lose the body of a POST
			.version(HttpClient.Version.HTTP_1_1)
			.build());
		requests.setReadTimeout(properties.readTimeout());
		this.http = builder.clone().requestFactory(requests).build();
		if (!properties.configured() && !(properties.url().isEmpty() && properties.key().isEmpty())) {
			log.warn("Only one of APP_NOTIFY_URL and APP_NOTIFY_KEY is set: no messages about new episodes");
		}
	}

	/** Whether the address and the key are both set. */
	public boolean configured() {
		return properties.configured();
	}

	/**
	 * Sends one message; returns whether the service took it.
	 *
	 * @throws org.springframework.web.client.RestClientException when it isn't reachable or refuses the message
	 */
	public boolean send(EpisodeMessage message) {
		return http.post()
			.uri(properties.url())
			.header("Authorization", "Bearer " + properties.key())
			.contentType(MediaType.APPLICATION_JSON)
			.body(message)
			.retrieve()
			.toBodilessEntity()
			.getStatusCode()
			.isSameCodeAs(HttpStatus.CREATED);
	}

}
