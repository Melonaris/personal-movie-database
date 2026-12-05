package com.pmdb.model.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The version of the running app, from the container's {@code APP_VERSION}. The release does not write it into any
 * file: production sets it next to the image tag. Empty when unset (development); the footer then shows
 * {@code development-SNAPSHOT}.
 */
@ConfigurationProperties(prefix = "app")
public record VersionProperties(String version) {

	public VersionProperties {
		version = version == null ? "" : version.strip();
	}

}
