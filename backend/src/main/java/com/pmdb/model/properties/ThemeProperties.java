package com.pmdb.model.properties;

import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The hue of the app's colours for development and the demo ({@code APP_THEME_HUE}); production sets it in front of the
 * app, where the reverse proxy answers {@code /_sso/theme.css} itself. Empty when unset (the app is then neutral grey);
 * anything but a number from 0 to 360 stops the start.
 */
@ConfigurationProperties(prefix = "app.theme")
public record ThemeProperties(String hue) {

	private static final Pattern NUMBER = Pattern.compile("\\d{1,3}(\\.\\d+)?");

	public ThemeProperties {
		hue = hue == null ? "" : hue.strip();
		if (!hue.isEmpty() && (!NUMBER.matcher(hue).matches() || Double.parseDouble(hue) > 360)) {
			throw new IllegalStateException("APP_THEME_HUE must be a number from 0 to 360, not \"" + hue + "\".");
		}
	}

}
