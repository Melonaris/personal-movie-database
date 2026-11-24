# Code review 2026-11-24 (Studio and network, step 21.10)

Read-only review of step 21 (plan.md → Feature 12): `git diff 61fa9f5..4d51b79` (61fa9f5 = before step 21, 4d51b79 = `step 21.9`, 105 files: V9, the `Studio` / `Network` entities, `StudioRepository` / `NetworkRepository`, the visibility specs, `LabelService`, `FieldStateService`, `TmdbService` / `TmdbMapper`, export / import file version 6, the demo seed version 6, the frontend models, `utils/company-ticks.ts`, the Check step, the comparison screen, the form, the detail page, the Preview, the query builder, and the tests), checked against `CLAUDE.md`, `docs/plan.md` (Feature 12 with "As built (step 21)", Feature 3 with the leak checklist and the residual risks), `docs/architecture.md` (Hidden filtering, Specifications, Field metadata, API shape, Export and import, "Studio and network (step 21)", Normal and full build, Demo build, the field checklist), step 21 in `docs/build-steps.md` and progress.md (session 73, the step 21 review notes). Nothing was changed by the review.

Test status at 4d51b79: session 73 reports `./mvnw test` (641 tests, 6 skipped), `./mvnw test -Pdemo` (682, 10 skipped) and `npm test -- --watch=false` green. The review ran `./mvnw -q test -Dtest='StudioNetworkTest,TmdbStudioNetworkTest,ArchitectureTest'` (green), `node scripts/check-architecture.mjs` (passed, 202 files) and `node scripts/check-build.mjs` / `--demo` on the builds in `dist/` (made after the 21.8 commit; passed: 43 normal and 43 full files, 24 only in the full build; the demo pair 42 / 42, 26).

How it was checked besides reading: every normal-mode path a studio or network can take was followed from the controller to the query (responses, suggestions, search, the TMDB preview and diff, linking by name and by TMDB id, errors, field states, export, import, the demo seed, the full-only endpoints, the normal build); ArchUnit's `getTargetOwner()` semantics for R108; Jackson's error path for R105.

Every finding has a `Status:` line for the fixers. Update it to `done (<commit>)`, `won't fix (<reason>)` or `moved to R<n>`. Commit messages: `review R<n>: <what>`. Numbering continues after R101 (the restyle review).

**Severity:** bug · test · rule · cleanup · doc · decision. **Sizes:** S = mechanical, < 30 min; M = local design change; L = cross-cutting.

**Summary:** hidden mode holds. No path tells a normal session about a hidden studio or network, or about one only hidden or trashed entries carry: entry responses, field states and the export read the session-filtered lists (`LabelService.visible*`, mapped explicitly), suggestions and the backfill use `studioVisibleTo` / `networkVisibleTo`, the search goes through `EntrySpecs.hasLabel`, the preview and the diff drop hidden ones (`TmdbService.forSession` → `tmdbIdsHiddenFrom`; the diff's current side comes from `EntryWithStates`), `findForLinking` results are only linked, a hidden label is never found by name in normal mode, the "not a studio of this title" check runs against TMDB's unfiltered list so a hidden one answers like a visible one, `PATCH /api/studios|networks/{id}` is full-only and listed in `FULL_ONLY_ENDPOINTS`, and no `.full` file changed. The accepted residual risks 1, 4 and 6 widen exactly as for genres. The findings are two small correctness gaps (R105 error keys, R106 an empty TMDB id list), one test gap (R107), stale docs (R102–R104), the three duplications of the progress notes (R108, R109, R112) plus two smaller ones (R110, R111), and one decision about the hide action (R113).

---

## Wave 1: rules and docs

**Suggested model:** sonnet, medium effort (text only).

### R102: plan.md Feature 12 "Data model" still promises a unique name index and the genre name length
- **Where:** `docs/plan.md` 737–738 (Feature 12 → "Data model (migration V9)": `name TEXT NOT NULL` "(the genre name rules and length)", "unique index on (`lower(name)`, `hidden`) like tags and genres since V2"; the network bullet "the same"); the same in `docs/build-steps.md` step 21.2 ("unique (`lower(name)`, `hidden`)", "unique name per hidden flag ignoring case").
- **What's wrong:** V9 has no name index and a 1 to 300 length (`studio_name_check`), as "As built (step 21)" 772–773 explains. The data model bullet now contradicts the As-built bullet two screens below it. CLAUDE.md: plan.md describes the app as it is, "drop outdated text instead of appending".
- **Why it matters:** the next feature that reads the data model (or a migration author) builds on an index that doesn't exist.
- **Fix:** rewrite the two bullets as built (`tmdb_company_id INTEGER UNIQUE` with its CHECK, `name TEXT NOT NULL` 1 to 300 characters, no unique name index, see "As built"); shorten the As-built bullet to the reason. build-steps.md 21.2 goes to the archive with 21.12; correct it there in passing.
- **Severity:** doc · **Size:** S · **Decision:** no
- Status: done (c327e7d)

### R103: Feature 3's residual risks 1, 4 and 6 don't name studios and networks
- **Where:** `docs/plan.md` 169 ("Hidden genres and tags"), 203 (risk 1), 206 (risk 4), 208 (risk 6); Feature 12 → "Hidden mode" (769) says these risks "widen to studios and networks the same way as for genres (one test each)".
- **What's wrong:** composers, filmmakers and actors each got a sentence and their test names in the risk texts; studios and networks only in the leak checklist line. The risks are where the user's acceptances live, so the widening is not recorded where it was accepted.
- **Fix:** one sentence each: risk 1 (the preview and the comparison screen omit TMDB studios / networks whose label is hidden; test `TmdbStudioNetworkTest.inNormalModeHiddenOnesAreLeftOutAndLinkedSilentlyByTheirId`), risk 4 (`tmdbStudioIds` / `tmdbNetworkIds` or an import file carrying the TMDB id of a hidden one links it silently, same test plus R107's), risk 6 (a typed, imported or TMDB-linked studio or network only hidden or trashed entries carry gives its spelling; `HiddenModeLeakTest.residualRisk6LinkingAStudioOrNetworkOnlyHiddenOrTrashedEntriesCarryGivesItsSpelling` plus R107's). Add "studios, networks" to the "Hidden genres and tags" bullet's title or a pointer to Feature 12.
- **Severity:** doc · **Size:** S · **Decision:** no
- Status: done (0fa0f5a)

### R104: architecture.md still lists only tags and genres (and three full-only endpoints) in places step 21 changed
- **Where:** `docs/architecture.md` 381 ("Today these are `PATCH /api/tags/{id}`, `PATCH /api/genres/{id}` and (step 13) `PATCH /api/people/{id}`"), 73 ("Normal-mode edits of tags and genres only replace the visible labels ...; the label lists in responses come from `LabelService.visibleTags` / `visibleGenres`"), 159 (`ExportService.export` "via `LabelService.visibleTags` / `visibleGenres`"), 160 ("The mapper maps `tags`, `genres` and `unknownFields` **explicitly**").
- **What's wrong:** `PATCH /api/studios|networks/{id}` are full-only too (line 29 of the same file says so); the edits, the response lists and the export also cover `studios` / `networks` (`LabelService.visible`, `visibleStudios` / `visibleNetworks`, the explicit `studios` / `networks` mappings in `ExportMapper` 85–86 / 97–98, which matter for the same leak reason).
- **Fix:** name the two endpoints on 381; say "labels (tags, genres, studios, networks)" and `LabelService.visible` on 73 and 159; add `studios`, `networks` to the explicit mappings on 160.
- **Severity:** doc · **Size:** S · **Decision:** no
- Status: done (736c1f0)

---

## Wave 2: correctness and hidden mode

**Suggested model:** opus, high effort (request handling and the hidden-mode tests).

### R105: A malformed `studios` / `networks` value is keyed `studios` / `networks` instead of the field key
- **Where:** `backend/src/main/java/com/pmdb/controller/ApiExceptionHandler.java` 210–219 (`fieldKey`: `tags`, `genres`, `directors`, `creators` only), used by `unreadable` 101 and `invalidRequest` 77; `docs/architecture.md` 439 (the checklist's "Another label kind" doesn't name `fieldKey`).
- **What's wrong:** `{"studios": "A24"}` (or `[{"name": "A24"}]`) fails in Jackson with the property `studios`; `fieldKey("studios")` returns it unchanged, and `labelled` finds no field of that key, so the answer is `400 {"errors": {"studios": "must be a list"}}`, while the same mistake on genres is `{"errors": {"genre": "Genres must be a list"}}`. architecture.md → API shape: "error keys always use field keys".
- **Why it matters:** clients and the frontend place errors by field key (`readableErrors`, the form's rows); this one would land nowhere. The next label kind would repeat the gap, because the checklist doesn't name the place.
- **Fix:** `case "studios" -> "studio"; case "networks" -> "network";` in `fieldKey`; a case in `StudioNetworkTest.malformedUnknownOrMisplacedValuesAre400` (`"studios": "A24"` → key `studio`, "Studio must be a list"); add `ApiExceptionHandler.fieldKey` to the "Another label kind" checklist line.
- **Severity:** rule · **Size:** S · **Decision:** no
- Status: done (6058892)

### R106: An empty (or null) `tmdbStudioIds` / `tmdbNetworkIds` asks TMDB and refuses an entry without TMDB id
- **Where:** `backend/src/main/java/com/pmdb/controller/dto/entry/EntryRequest.java` 370–373 / 380–383 (null becomes `List.of()`), `service/LabelService.java` 255 (`tmdbIds == null ? Set.of() : tmdbCompanies(...)`), 280–283 (`tmdbCompanies` throws without `entry.getTmdbId()`, else `tmdbTitles.fetchForEntry`).
- **What's wrong:** an empty list is not null, so `PATCH {"tmdbStudioIds": []}` on a hand-made entry answers `400 studio "TMDB studios need the entry's TMDB id"`, and on a TMDB entry it fetches the title for nothing (a `503 tmdb` while TMDB is down, though nothing is to be resolved). The directors document the opposite: "`[]` clears without asking TMDB" (architecture.md "Director and creator"). Genres need the call even for an empty list (normal mode adds the title's hidden genres), studios and networks don't ("As built": hidden ones are never added unasked), so following the genres here has no reason.
- **Why it matters:** the frontend never sends an empty list today (`sendCompanies` leaves it out), so it hits API clients and any later caller; a request that adds nothing should not depend on TMDB.
- **Fix:** `tmdbIds == null || tmdbIds.isEmpty() ? Set.of() : ...` in `setCompanies`; tests in `TmdbStudioNetworkTest`: `{"tmdbStudioIds": []}` on an entry without TMDB id is 200 and changes nothing, `{"tmdbStudioIds": [], "studios": ["A24"]}` sets A24 (no TMDB request: WireMock count). Note it in plan.md Feature 12 "As built" → Errors.
- **Severity:** bug · **Size:** S · **Decision:** no
- Status: done (447a43a)

### R107: The import and TMDB-id variants of residual risks 4 and 6 have no studio / network test
- **Where:** `service/LabelService.java` 446–456 (`importedCompany`: a TMDB id goes to `companyFor` → `findForLinking`, hidden or not; a name to `findNamed`), 298–307 (`companyFor`); tests: `ExportImportTest.studiosAndNetworksAreLinkedLikeGenresAndNeverToAHiddenOneInNormalMode` (its hidden network has no TMDB id; nothing only hidden entries carry), `TmdbStudioNetworkTest` (risk 4 by create only), `HiddenModeLeakTest.residualRisk6LinkingAStudioOrNetworkOnlyHiddenOrTrashedEntriesCarryGivesItsSpelling` (typed names only).
- **What's wrong:** three normal-mode paths are untested: (a) an import file whose studio carries the TMDB id of a hidden studio (links it, the entry shows none: risk 4); (b) an import file or `tmdbStudioIds` naming the TMDB id of a visible-flagged studio only hidden or trashed entries carry (linked with its existing spelling: risk 6); (c) an imported name of such a studio (risk 6). The genres have all three (`ExportImportTest.residualRisk6AnImportedNameOnlyAHiddenEntryUsesGetsItsExistingSpelling`, `TmdbGenreLinkingTest.residualRisk6ATmdbGenreOnlyAHiddenEntryUsesKeepsItsSpelling`). The code is right today; the risks are accepted on the condition that nothing beyond them is revealed, which only a test keeps true.
- **Fix:** one test in `ExportImportTest` for (a) and (c) (no `SECRET` in the import answer or the entry, the hidden row linked, `count(*)` of the name stays 1), one in `TmdbStudioNetworkTest` for (b); list the import one under `POST /api/import` in `HiddenModeLeakTest.WRITE_ENDPOINT_TESTS`; name them in R103's risk texts.
- **Severity:** test · **Size:** S · **Decision:** no
- Status: done (641b933)

---

## Wave 3: foundations

**Suggested model:** opus, high effort (the guarded repositories and their ArchUnit rules).

### R108: `Studio` / `Network` and `StudioRepository` / `NetworkRepository` are copies (progress note 1)
- **Where:** `model/entity/Studio.java` / `Network.java` (84 lines each, differing in the table, the TMDB id column and the Javadoc), `repository/StudioRepository.java` / `NetworkRepository.java` (88 lines each, `diff` shows only names, the two visibility specs and the Javadoc); `ArchitectureTest` 214–217 (`GUARDED_REPOSITORIES`), 341–350 (`LINK_ONLY_CALLERS`), 318–338 / 352–364 (both rules key on `call.getTargetOwner()`).
- **What's wrong:** every rule of the two kinds exists twice in the layer that guards hidden data; a fix to one (e.g. the ordering of `findNamed`) can miss the other, and a third kind would copy it again.
- **Fix:** `@MappedSuperclass` `CompanyLabelEntity` (id, `tmdbId`, name, hidden, createdAt, the accessors) with `@AttributeOverride(name = "tmdbId", column = @Column(name = "tmdb_company_id"))` / `"tmdb_network_id"` on the two entities; `@NoRepositoryBean interface CompanyLabelRepository<L extends CompanyLabelEntity>` with today's default methods, the derived `findByTmdbId` / `findFirstByNameIgnoreCaseAndHiddenOrderByTmdbIdAscIdAsc`, and two abstract hooks `visibleTo(ctx)` / `hiddenFrom(ctx)` that the two interfaces implement with `studioVisibleTo` / `studioHiddenFrom` (one line each). ArchUnit: callers that use the `StudioRepository` / `NetworkRepository` type keep their target owner, so today's keys still match; add `CompanyLabelRepository` to `GUARDED_REPOSITORIES` and `CompanyLabelRepository.findForLinking` to `LINK_ONLY_CALLERS` (only `LabelService`), so a call through the base type is caught as well, and plant one such call in a throwaway check to see the rule fail. `CompanyKind` can then hold the repository instead of three lambdas. Genres stay as they are unless R112 is taken (their attribute is `tmdbGenreId`).
- **Severity:** cleanup · **Size:** M · **Decision:** no
- Status: won't fix (the user chose waves 1 and 2 only, 2026-11-24)

---

## Wave 4: upper layers

**Suggested model:** sonnet, medium effort (frontend refactors with their specs).

### R109: `utils/company-ticks.ts` repeats `utils/filmmaker-ticks.ts` (progress note 2)
- **Where:** `frontend/src/app/utils/company-ticks.ts` 1–81 and `utils/filmmaker-ticks.ts` 1–84 (`firstOnly` / `firstTwo`, `alreadyCarried` / `alreadyNamed`, `tickedCompanies` / `tickedOf`, `isCompanyTicked` / `isTicked`, `companyToggled` / `toggled`, `sendCompanies` / `sendTicked`, `hasId`, `idsOf`), and the wrappers in `components/tmdb-check/tmdb-check.component.ts` 406–420 and `components/tmdb-diff/tmdb-diff.component.ts` 164–181 next to the filmmaker ones.
- **What's wrong:** the same six functions twice; they differ only in the id accessor (`tmdbId` / `tmdbPersonId`), the default count (1 / 2) and the request property names.
- **Fix:** one `utils/candidate-ticks.ts` with a small descriptor per field key (`{ idOf, defaultCount, names, ids }`) for `director`, `creator`, `studio`, `network`, and functions taking it (`defaultTicks`, `alreadyHad`, `tickedIn`, `toggled`, `send`); the two components keep one ticked map and one set of wrappers for both kinds. The two spec files merge into one with the cases of both (three candidates → only the first studio, the first two directors; none → nothing).
- **Severity:** cleanup · **Size:** M · **Decision:** no
- Status: won't fix (the user chose waves 1 and 2 only, 2026-11-24)

### R110: Every label kind is another input pair and another ternary in the form, the Check step and the pages
- **Where:** `components/entry-form/entry-form.component.ts` 87–95 (four `*Labels` and four `*Suggestions` inputs), 117–136 (`labelsFor`, `suggestionsFor`, `kindFor` as chained ternaries, line 119 one 150-character line); `components/tmdb-check/tmdb-check.component.ts` 136–137, 424–446 (`chipSuggestions`, the kind in `searchLabels`); `pages/detail/detail.page.html` 20–25; `pages/add/add.page.html` 104–107 and 147–150; `pages/list/list.page.ts` 424–433; `utils/field-values.ts` 41–59 already has `LabelKey`, `isLabelKey` and `labelsOf`.
- **What's wrong:** step 21 added the fourth pair of inputs to `entry-form` and `tmdb-check` and a branch to each lookup; `kindFor` re-implements `isLabelKey`, `labelsFor` re-implements `labelsOf` for the form's inputs.
- **Fix:** `entry-form` takes `labels: Partial<Record<LabelKey, Label[]>>` (the detail page passes them from the entry with `labelsOf`) and both components take `suggestions: Partial<Record<LabelKind, Label[]>>` (the pages build it once from `labelSuggestions`); `kindFor` becomes `isLabelKey(key) ? key : 'tag'`; `list.page.onLabelSearch` maps the field key with one lookup table. Specs of the form, the Check step and the three pages follow.
- **Severity:** cleanup · **Size:** M · **Decision:** no
- Status: won't fix (the user chose waves 1 and 2 only, 2026-11-24)

---

## Wave 5: mechanical cleanup

**Suggested model:** sonnet, low effort.

### R111: Six copies of the "insert a studio or network and link it" test helper
- **Where:** `backend/src/test/java/com/pmdb/HiddenModeLeakTest.java` 192, `controller/ExportImportTest.java` 163, `controller/TmdbStudioNetworkTest.java` 67, `repository/VisibilitySpecsTest.java` 162, `SchemaTest.java` 340, `service/SearchServiceTest.java` 279 (`companyLabel` / `label`, the same `insert into <table> (id, name, hidden, <id column>)` plus `insert into entry_<table>`).
- **Fix:** one public static `companyLabel(JdbcTemplate, table, name, hidden, tmdbId, UUID... entries)` in `controller/TestData` (already shared by these tests for `wipe`); the six callers use it.
- **Severity:** cleanup · **Size:** S · **Decision:** no
- Status: won't fix (the user chose waves 1 and 2 only, 2026-11-24)

---

## Wave 6: large changes needing the user's approval

Each with the recommended option first.

### R112: Genres keep their own linking path next to the generic one (progress note 3)
- **Where:** `service/LabelService.java` 347–405 (`setGenres`, `tmdbGenres`, `genreFor`) and 458–470 (`importedGenre`) next to 252–308 (`setCompanies`, `tmdbCompanies`, `companyFor`) and 446–456 (`importedCompany`).
- **What's wrong:** the same algorithm twice (hidden links kept in normal mode, current → visible by name → hidden by name in full mode → new; TMDB id → backfill of the one visible same-name label → new; import by id unless hidden, else by name). The real differences: genres add the title's hidden TMDB genres in normal mode, the attribute is `tmdbGenreId`, and `Genre` has no `hidden` constructor argument.
- **Options:** (a) `Genre` implements a `TmdbLabel` interface (`getTmdbId` / `setTmdbId` delegating to `tmdbGenreId`; `CompanyLabel` extends it), `CompanyKind` gets a flag `addsHiddenTitleOnes` (true for genres) and a genre kind; `setGenres`, `tmdbGenres`, `genreFor` and `importedGenre` go; residual-risk Javadoc moves to the kind. Covered by `TmdbGenreLinkingTest`, `HiddenModeLeakTest`, `ExportImportTest` (all must stay green unchanged). (b) Leave it: genres are the step 3 / 10 hidden-mode reference and the copy is about 60 lines.
- **Recommendation:** (a) after R108 (the repository base makes the kinds plain data), else (b).
- **Severity:** decision · **Size:** M · **Model:** opus, high
- Status: won't fix (the user chose waves 1 and 2 only, 2026-11-24)

### R113: Studios and networks can only be hidden through the API
- **Where:** plan.md Feature 12 → Decisions ("A studio or network can be **hidden on its own**, like genres and actors (full mode only)"), "As built" → "Hiding in the UI"; build-steps 21.8 ("the full-mode hide toggle and icon in the `.full` files where the genres' are"), 21.11 ("hide one in full mode"); actors have their toggle in `components/person-options/*.full.*` (entry page cast, person page).
- **What's wrong:** the closest reading followed the genres, which have only `PATCH /api/genres/{id}` and the eye-off icon. The decision named actors too, and they have a full-build toggle; as built, a full-mode user can't hide a studio without a terminal, and the manual check 21.11 has to use `curl`.
- **Options:** (a) a full-build slot like `person-options`: `components/label-options` (stand-in renders nothing, the `.full` file a small "Hidden" toggle) beside each studio / network chip on the detail page, saving through a `.full` service (`PATCH /api/studios|networks/{id}`), then a reload of the entry; the same slot could later serve genres and tags; build check, both spec variants, `fileReplacements`. (b) Keep it API-only and say so in plan.md (21.11 hides by `curl`).
- **Recommendation:** ask the user; (a) if hiding a studio is something to do from the app, since that was the point of "on its own". (a) must keep the normal build free of the slot's text and endpoint (`check-build.mjs`).
- **Severity:** decision · **Size:** M (a) · **Model:** opus, high (normal / full separation)
- Status: done (55c26b2); approved by the user (2026-11-24): option (a), a full-mode toggle in a `.full` slot like `person-options`

---

## The six deviations under "As built (step 21)"
- **No unique name index:** sound. With `(lower(name), hidden)` unique, normal mode linking TMDB's "A24" while a visible-flagged typed "A24" exists that only hidden entries carry (not a backfill candidate for normal mode, `studioVisibleTo`) would have to create a second "A24" and hit the index: a `DataIntegrityViolation` answer that normal mode could learn from. It also spares hiding the tags' merge. TMDB really has companies of one name. The data model text needs R102.
- **Name length 1 to 300:** sound. `studio_name_check`, `FieldStateService.validateLabels` (257–261), `ImportService.validateLabels` and `TmdbMapper.labelName` agree; Java counts UTF-16 units, so the service is at most stricter than `char_length`, never looser.
- **TMDB's hidden ones are not added on their own:** sound, and required by the pick: adding them would put a studio on the entry that nobody ticked (visible as such in full mode), and normal mode sees the same either way. Tested.
- **Errors keyed by the field:** sound and like the genres', except the empty list (R106) and the Jackson path (R105).
- **No hide action in the UI:** a correct reading of "where the genres' are", but the decision also says "like actors"; see R113.
- **Detail page groups and the Preview's "None":** sound. Studios and networks can't be unknown, so "None" (not "Unknown") is right; a group without labels is hidden like the genres'.

## Not findings (checked, fine)
- **Hidden mode, reads:** `EntryWithStates` / `ExportedEntry` get `LabelService.visible*`; `EntryMapper` and `ExportMapper` map `studios` / `networks` explicitly (no `target = "."` leak); `FieldStateService.states` reads `VisibleLabels`, so an entry whose only studio is hidden is MISSING in normal mode (tested); `GET /api/studios|networks` use `studioVisibleTo` / `networkVisibleTo` (not hidden and carried by a visible live entry; `VisibilitySpecsTest` covers hidden, only-hidden, only-trashed, unused); `HiddenModeLeakTest` calls both automatically with the seed's hidden, only-hidden and only-trashed labels; the search case tests EQ / NEQ / IN against a nonexistent name byte for byte.
- **Hidden mode, TMDB:** `forSession` filters both lists by `tmdbIdsHiddenFrom` (null stays null for a movie's networks); the diff's current side is the entry's visible list, so a hidden link never makes `studio` differ (tested); the candidate check of `tmdbStudioIds` uses TMDB's unfiltered title, so a hidden one's id answers like a visible one's (risk 4, tested); adult titles answer like unknown ids through `fetchForEntry`.
- **Hidden mode, writes:** `setCompanies` keeps hidden links in normal mode (tested on both kinds); `findNamed` returns nothing hidden for a normal session; the backfill follows the genres' R10 rule (normal mode only fills in a label it can see), so unlike the filmmakers (20.10 finding 1) normal mode never writes to a row it can't see; `findNamed` prefers a TMDB row of the name even when only hidden entries carry it over a typed one normal mode sees: the genres' order, covered by residual risk 6; the import reads `hidden` raw and only for a full session, keyed by position (`entries[0].studios[1].hidden`).
- **Full-only endpoints:** `FullAccessLabelController` only; `FULL_ONLY_ENDPOINTS` lists both and the comparison with an unknown path runs with the hidden studio's and network's ids.
- **Normal build:** no `.full` file changed; the full-mode marker is `app-item-badge` on chips as for genres; no marker word in new shared code; both build checks pass.
- **Correctness:** the Check step ticks only the first candidate (`firstOnly`), sends the ticked ids, none → field absent (MISSING, no task), switched off or without candidates → names; the comparison rule matches plan.md (TMDB id, else name ignoring case; TMDB without candidates never differs) on both sides, and its start ticks are the carried ones, else the first; taking it over replaces the visible list (tested); the detail link is `/?adv={"field":"studio","cmp":"IN","value":[name]}` and `fromFilter` wraps a bare condition; a movie's `networks` are "does not apply" on create, PATCH and import; import errors are keyed `entries[n].studios` / `.networks`.
- **Layers and rules:** repositories only in `LabelService` / `TmdbService` with a `SessionContext`; `findForLinking` only from `LabelService` (`LINK_ONLY_CALLERS`, green); both repositories in `GUARDED_REPOSITORIES`; `DemoResetRepository.wipeLibrary` truncates the four tables; `hibernate.default_batch_fetch_size: 100`, so the two new lazy sets add no per-entry queries to list pages; CLAUDE.md's link-only list is current.
