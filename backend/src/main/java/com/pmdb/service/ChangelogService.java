package com.pmdb.service;

import com.pmdb.exception.NotFoundException;
import com.pmdb.model.ChangelogVersion;
import com.pmdb.model.ChangelogVersion.Section;
import com.pmdb.model.SessionContext;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/**
 * The changelog page's data (docs/architecture.md → "Changelog page"): the repository's {@code CHANGELOG.md} and
 * {@code CHANGELOG.full.md}, which the Dockerfile copies into the jar at {@code changelog/}. Normal mode gets
 * {@code CHANGELOG.md} only; full mode gets both, merged per version (the full file's entries appended under their
 * section, versions only the full file has included). Both answers have the same shape and the same ordering rules, so
 * nothing in a normal answer shows that anything was left out. Only released versions are shown ({@code Unreleased} is
 * left out, as in a released image it is empty anyway). Without {@code CHANGELOG.md} (a build that did not copy
 * it) both modes get the same bare 404.
 * <p>
 * Format: {@code ## [x.y.z] - date} (or {@code ## [Unreleased]}), {@code ### Added|Changed|Fixed|...},
 * {@code - entry}; a non-blank line that is no heading or entry continues the entry above it; everything before the
 * first version heading (the file's own header) is left out, so are {@code Unreleased} and sections and versions
 * without entries.
 */
@Service
public class ChangelogService {

	/** Where the Dockerfile puts the two files on the classpath. */
	static final String NORMAL_RESOURCE = "changelog/CHANGELOG.md";

	static final String FULL_RESOURCE = "changelog/CHANGELOG.full.md";

	private static final String UNRELEASED = "unreleased";

	/** The usual section order; other titles follow in the order they first appear. */
	private static final List<String> SECTION_ORDER = List.of("added", "changed", "deprecated", "removed", "fixed",
			"security");

	private static final Pattern VERSION_HEADING = Pattern.compile("^## \\[([^\\]]+)\\](?:\\s*-\\s*(.*))?$");

	/** Null when the build has no {@code CHANGELOG.md}. */
	private final List<ChangelogVersion> normal;

	private final List<ChangelogVersion> full;

	public ChangelogService() {
		this(read(NORMAL_RESOURCE), read(FULL_RESOURCE));
	}

	/** The two files' texts; null = the file is missing. */
	ChangelogService(String normalText, String fullText) {
		if (normalText == null) {
			this.normal = null;
			this.full = null;
		}
		else {
			// merged with nothing: one version per heading name, exactly as in the full answer
			this.normal = sorted(merge(parse(normalText), List.of()));
			this.full = sorted(merge(parse(normalText), fullText == null ? List.of() : parse(fullText)));
		}
	}

	/** Every released version with entries, newest first. */
	public List<ChangelogVersion> changelog(SessionContext ctx) {
		if (normal == null) {
			throw new NotFoundException();
		}
		return ctx.fullAccess() ? full : normal;
	}

	// -----------------------------------------------------------------------------------------------------------------

	private static String read(String resource) {
		ClassPathResource file = new ClassPathResource(resource);
		if (!file.exists()) {
			return null;
		}
		try (InputStream in = file.getInputStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Cannot read " + resource, e);
		}
	}

	/** The released versions of one file, in the file's order, without empty sections and versions. */
	static List<ChangelogVersion> parse(String text) {
		List<ChangelogVersion> versions = new ArrayList<>();
		List<Section> sections = null;
		List<String> items = null;
		for (String raw : text.split("\\R")) {
			String line = raw.strip();
			Matcher heading = VERSION_HEADING.matcher(line);
			if (heading.matches()) {
				String name = heading.group(1).strip();
				sections = new ArrayList<>();
				items = null;
				versions.add(new ChangelogVersion(name, heading.group(2) == null ? "" : heading.group(2).strip(),
						sections));
			}
			else if (sections == null || line.isEmpty()) {
				continue;
			}
			else if (line.startsWith("## ")) {
				// a malformed version heading: its lines belong to no version
				sections = null;
				items = null;
			}
			else if (line.startsWith("### ")) {
				items = new ArrayList<>();
				sections.add(new Section(line.substring(4).strip(), items));
			}
			else if (line.startsWith("- ") && items != null) {
				items.add(line.substring(2).strip());
			}
			else if (items != null && !items.isEmpty()) {
				items.set(items.size() - 1, items.getLast() + " " + line);
			}
		}
		return versions.stream()
			.filter(v -> !key(v.version()).equals(UNRELEASED))
			.map(v -> new ChangelogVersion(v.version(), v.date(),
					v.sections().stream().filter(s -> !s.items().isEmpty()).toList()))
			.filter(v -> !v.sections().isEmpty())
			.toList();
	}

	/**
	 * {@code base} with {@code extra}'s entries added: under the section of the same title (ignoring case) of the same
	 * version, else as a new section or version. The date is {@code base}'s if it has one.
	 */
	static List<ChangelogVersion> merge(List<ChangelogVersion> base, List<ChangelogVersion> extra) {
		Map<String, ChangelogVersion> merged = new LinkedHashMap<>();
		for (ChangelogVersion v : base) {
			merged.merge(key(v.version()), v, ChangelogService::combine);
		}
		for (ChangelogVersion v : extra) {
			merged.merge(key(v.version()), v, ChangelogService::combine);
		}
		return List.copyOf(merged.values());
	}

	private static ChangelogVersion combine(ChangelogVersion a, ChangelogVersion b) {
		Map<String, Section> sections = new LinkedHashMap<>();
		for (Section s : a.sections()) {
			sections.merge(key(s.title()), s, ChangelogService::combine);
		}
		for (Section s : b.sections()) {
			sections.merge(key(s.title()), s, ChangelogService::combine);
		}
		return new ChangelogVersion(a.version(), a.date().isEmpty() ? b.date() : a.date(),
				List.copyOf(sections.values()));
	}

	private static Section combine(Section a, Section b) {
		List<String> items = new ArrayList<>(a.items());
		items.addAll(b.items());
		return new Section(a.title(), List.copyOf(items));
	}

	private static String key(String name) {
		return name.strip().toLowerCase(Locale.ROOT);
	}

	/**
	 * Newest first by version number (numerically per part; a part that is no number after the numbers); sections in
	 * the usual order. The same rules in both modes.
	 */
	static List<ChangelogVersion> sorted(List<ChangelogVersion> versions) {
		Comparator<Section> bySection = Comparator.comparingInt(s -> {
			int i = SECTION_ORDER.indexOf(key(s.title()));
			return i < 0 ? SECTION_ORDER.size() : i;
		});
		return versions.stream()
			.sorted(ChangelogService::newestFirst)
			.map(v -> new ChangelogVersion(v.version(), v.date(), v.sections().stream().sorted(bySection).toList()))
			.toList();
	}

	private static int newestFirst(ChangelogVersion a, ChangelogVersion b) {
		String[] x = a.version().split("\\.");
		String[] y = b.version().split("\\.");
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			int c = comparePart(i < x.length ? x[i] : "0", i < y.length ? y[i] : "0");
			if (c != 0) {
				return -c;
			}
		}
		return 0;
	}

	private static int comparePart(String a, String b) {
		boolean aNumber = a.matches("\\d{1,9}");
		boolean bNumber = b.matches("\\d{1,9}");
		if (aNumber && bNumber) {
			return Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
		}
		if (aNumber != bNumber) {
			return aNumber ? 1 : -1;
		}
		return a.compareTo(b);
	}

}
