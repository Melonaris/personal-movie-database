package com.pmdb.model.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The user's notification service (step 35, plan.md → Feature 26): {@code url} is the full address messages are posted
 * to ({@code APP_NOTIFY_URL}, e.g. {@code http://notify:8081/intake/messages}), {@code key} this app's sender key there
 * ({@code APP_NOTIFY_KEY}), sent as {@code Authorization: Bearer} and never logged. Without both, new episodes are
 * neither recorded nor sent.
 */
@ConfigurationProperties(prefix = "app.notify")
public record NotifyProperties(String url, String key, @DefaultValue("5s") Duration connectTimeout,
		@DefaultValue("10s") Duration readTimeout) {

	public NotifyProperties {
		url = url == null ? "" : url.strip();
		key = key == null ? "" : key.strip();
	}

	public boolean configured() {
		return !url.isEmpty() && !key.isEmpty();
	}

	@Override
	public String toString() {
		return "NotifyProperties[url=" + url + ", key=" + (key.isEmpty() ? "not set" : "redacted") + "]";
	}

}
