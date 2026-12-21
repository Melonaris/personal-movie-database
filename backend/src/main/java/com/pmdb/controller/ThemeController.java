package com.pmdb.controller;

import com.pmdb.model.properties.ThemeProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /_sso/theme.css}, which every page links: the one CSS variable the app's colours are derived from. Behind the
 * reverse proxy the request never reaches the app; this answers in development and the demo, without a session, and
 * only while {@code APP_THEME_HUE} is set (else 404).
 */
@RestController
public class ThemeController {

	private final ThemeProperties theme;

	public ThemeController(ThemeProperties theme) {
		this.theme = theme;
	}

	@GetMapping("/_sso/theme.css")
	public ResponseEntity<String> themeCss() {
		if (theme.hue().isEmpty()) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok()
			.contentType(new MediaType("text", "css"))
			.cacheControl(CacheControl.noStore())
			.body(":root { --hue: " + theme.hue() + "; }\n");
	}

}
