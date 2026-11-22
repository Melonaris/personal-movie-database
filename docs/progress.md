# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** step 17.6 (Advanced panel; Search page removed). Still open: the user's backup of the real DB before the first start (runs V2–V7)
- **Model choice changes:**
  - Step 3: opus instead of fable (user's choice, 2026-11-17; Fable needed usage credits)
  - Step 6: opus instead of fable (user's choice, 2026-11-18)

## Checklist

Steps 1 to 16 (incl. 3R and R) are done; their checklists are in [progress-archive.md](archive/progress-archive.md).

### Step 17: UI rework (sonnet, high)
- [x] 17.1 Design (plan.md Feature 8, this step), user approval
- [x] 17.2 Backend: sort-only keys createdAt, updatedAt, watchStarted
- [x] 17.3 utils/library-query (URL state, search request)
- [x] 17.4 Library page on the search endpoint: title, quick filters, type, sort, list-options conditions
- [x] 17.5 Progress line and needs-input badge
- [ ] 17.6 Advanced panel; Search page removed
- [ ] 17.7 Add dialog
- [ ] 17.8 Continue watching page removed
- [ ] 17.9 Top bar, More menu, task badge
- [ ] 17.10 Old-route redirects and link fixes
- [ ] 17.11 Phone layout
- [ ] 17.12 Docs as built, full suites, manual check
- [ ] 17.13 Review file, user picks the findings
- [ ] 17.14 Approved review waves applied
- [ ] 17.15 Archive

## Review notes
Found by the self-reviews, not fixed there because they touch code outside the reviewed step or need a design decision. For the later full review.

- **Step 13 (self-review 13.16):**
  1. `CastRoleRepository` queries join the actor more than once: `castVisibleTo` joins `person` for the hidden flag, `withPerson()` fetches it, and `ROLE_ORDER` sorts by `person.name` (Spring adds a join). Correct, but a role list is a three-way join on `person`; a fetch join reused by the spec and the sort would do. Fine at a personal library's size.
  2. `CastService.resolve` reads the whole TMDB title (cached) for a one-role pick and searches its roles linearly (`TmdbValues.role`); fine for casts of a few hundred.
  3. ~~The import creates every actor of the file, also those only skipped entries use~~: fixed by review R61 (actors only skipped entries name are no longer created); a later "unused actors" clean-up would still be a feature decision.
  4. The comparison screen offers TMDB's changes to attached roles nowhere (as designed); a role edited on TMDB keeps the user's text forever unless edited by hand.
  5. `PictureRequest.MESSAGE` repeats `PictureUrls.MESSAGE` (a DTO can't use the service's constant without a controller → service import for a constant); `CastTest.picturesAreSetChangedAndRemovedByUrl` compares the two answers byte for byte. Fixed by R63 (the DTO now uses `PictureUrls.MESSAGE` / `MAX_LENGTH`).
  6. CLAUDE.md's "Architecture rules" name `GenreRepository.findForLinking` as the deliberate non-filtering method; step 13 adds `PersonRepository.findForLinking` and `CastRoleRepository.roleKeysOf` (documented in architecture.md, not in CLAUDE.md, which the coordinator owns).
  7. The person page and the actor suggestions in full mode list actors without roles too (full mode sees every actor); a roleless actor's page is empty.
- **Step 12 (self-review 12.10):**
  1. The normal build's DOM has three empty custom elements per place (`<app-item-badge>`, `<app-entry-options>`, `<app-list-options>`). They name nothing, but a slot is visible; removing them would need directives that insert components (no host element) or per-page templates. Documented as part of residual risk 5.
  2. `EntryOptionsComponent.addTo(request)` is a public method the form calls through `viewChild`, a step beyond "inputs and outputs only"; the alternative (an output emitting the form's part on every change, including the start value) needs an effect that emits, which Angular discourages.
  3. `WebConfig.FrontendFile` is about 80 lines of `Resource` delegation, only to set `Cache-Control` per file (`HttpResource`); Spring has no per-resource header hook on the registration. Fine as is; replace if Spring adds one.
  4. The normal dev server (`npm start`) with the full password shows the `hidden` field as a plain form input (the normal build can't know it); documented in architecture.md and CLAUDE.md, never reachable in production.
  5. A full session caches nothing of the app (`no-store`); on localhost that costs nothing measurable. `private` + `Vary: Cookie` would allow caching if it ever matters.

- **Step 10 (self-review 10.6):**
  1. `TmdbSearchPage.totalResults` is never read (since step 4); after `withoutAdult` it still carries TMDB's count. Remove it, or adjust it if it is ever shown.
  2. `TmdbAdultTest.addFromFullPreview` and `TmdbApiTest.addFromPreview` build the same create request from a preview (genres → `tmdbGenreIds`, drop the computed counts, a status, `rating` unknown), and both classes have the same `ok()` helper. A shared helper in `EntryApi` would remove it; it touches step 4's `TmdbApiTest`.
  3. The adult / softcore fixtures are static copies derived from the recordings: re-recording (`TmdbFixtureRecorder`) doesn't regenerate them, and no live test checks that the real TMDB still sends `softcore` (`TmdbLiveTest` could assert the flags are present). The derivation script lived in the session scratchpad only; regenerating by hand is copy, change id / title / flags, drop the poster.
  4. `HiddenModeLeakTest.tmdbAdultTitlesDoNotExistInNormalMode` and `TmdbAdultTest` overlap on purpose (checklist copy and behaviour, like the saved searches in step 9, note 2).
- **Step 9 (self-review 9.5):**
  1. Saved searches can't be renamed or edited (save again, delete the old one), and the stored `{filter, sort}` is only checked when saved: a field removed by a later migration would make an old saved search fail with the search's 400 when run. Fine for a personal app; a rename endpoint or a "repair" hint would be a feature decision.
  2. `HiddenModeLeakTest` and `SavedSearchTest` both cover "normal mode can't see a full-mode saved search"; the leak test is the checklist copy, `SavedSearchTest` the behaviour. Merging them would mean moving the saved-search seed into the shared leak seed (outside this step's code).
  3. Pages that load data keep a `string | null` error each (list, continue, tasks, trash, export); a small shared "load error" signal helper would remove the repetition but touches pages of steps 3, 5, 7 and 8.
- **Step 8 (self-review 8.6):**
  1. `ExportService` and `EntryService.sortOf` / `TaskService` each define a title or creation-time `Sort` for "all live entries"; with the three of them a shared `EntrySorts` constant in `repository/spec` would do (touches `EntryService` and `TaskService`).
  2. `ImportService.preview` runs one `EntryService.similar` call (a trigram query, plus a TMDB-id query) per file entry, so a very large file makes a slow preview. Fine for a personal library; a batched check would need a new repository query.
  3. Export and import read the whole library into memory (no streaming). Fine at this size; the 20000-entry limit of the import request bounds the other direction.
  4. `WatchthroughService.checkProgress` and `EntryService.validateSeasons` became package-private so the import reuses them; the import builds throwaway `SeriesSeason` rows for the first. A small `SeasonRules` helper on `SeasonInfo` lists would avoid that, and touches steps 4 and 5.
- **Step 7 (self-review 7.6):**
  1. `EntrySpecs.fieldIsMissing` and `SpecificationBuilder.label` both derive the label collection from the field path (`"tags.name"` → `"tags"`) with the same `substring`. A small shared helper (e.g. on `FieldMetadata` or `EntrySpecs`) would remove the duplication; it touches step 6's `SpecificationBuilder`.
  2. `GET /api/tasks` always runs one count query per task field (7 today) besides the page query, also for every quick-fill step (`size=1`), which never shows the counts. Fine for a personal database; if it ever matters, a `counts=false` parameter or one grouped query (`count(*) filter (where ...)` per field) would do. Needs an API decision.
  3. `TaskService` sorts by title ignoring case then id, the same `Sort` as `EntryService.sortOf(TITLE)` (private there). Sharing it means touching `EntryService`.
  4. The quick-fill form gets no tag / genre suggestions (`labelSuggestions` is not wired into the tasks page), because tags and genres have `needs_input = false` and are never part of a task today. Wire it up if a label field ever needs input.

## Notes
Newest first. One entry per session or interruption: what was done, what is half-finished and where, decisions made that aren't in plan.md, and anything the next session must know.

Older notes (sessions 1 to 34) are in [progress-archive.md](archive/progress-archive.md).

### Session 36: step 17, UI rework (coordinator + one sonnet subagent)
- 17.1: design written into plan.md (Feature 8), step 17 in build-steps.md, this checklist. The user approved it with U1–U4 as proposed on 2026-11-22 ("Yes, build it").
- 17.2: `model/search/SortOnlyKey` (`createdAt`, `updatedAt`, `watchStarted`); `CheckedSearch.Sort` is now `{key, path, ignoreCase, dir}` (`Sort.of(field, dir)` / `Sort.of(sortOnlyKey, dir)`) instead of holding a `FieldMetadata`; `SearchService.checkSort` accepts the keys in both modes (a repeated one is "listed twice"); `SpecificationBuilder.sort` orders by the path (nulls last both ways, then title, then id). `Entry.watchStarted` is a read-only `@Formula` (subquery on the IN_PROGRESS watchthrough). Tests: `SearchSortOnlyKeysTest` (each order, ties, unknown key, no field / condition 400, a hidden series being watched is not listed or counted in normal mode), `SearchControllerTest.theSortOnlyKeysSortButAreNoFields`; `ArchitectureTest`, `HiddenModeLeakTest`, `EntityMappingTest`, `FieldPlumbingTest` green.
- 17.3: `utils/library-query.ts` (state ⇄ URL parameters, state → `SearchRequest`, sort presets `title|added|changed|release|started` and field sorts `<field>.asc|desc`, `ADVANCED_PATH = 'filter.children[0]'`). Closest readings: the URL's `page` is one-based (state zero-based); an `adv` deeper than 5 levels is unreadable; with an advanced filter the request always has the root AND with it as first child (so error positions stay predictable), without one the fixed conditions alone are the root AND; `buildFilter` got an optional root path; `MAX_DEPTH` of the query builder went from 6 to 5 because the library's AND root takes one of the backend's 6 levels (query-group spec follows). A field sort the session can't sort by falls back to the default (`effectiveSort(state, sortableKeys)`).
- 17.4: `pages/list/ListPage` is URL-driven (`ActivatedRoute.queryParamMap` → state → one `POST /api/entries/search`, `switchMap` so the last request wins); the first request waits for `/api/fields` (the sortable keys decide whether a field sort in the URL is usable). Title input: 300 ms debounce (`TYPING_DELAY_MS`, a plain timer), Enter filters at once, replaces the history entry; the URL's own echo never overwrites typing (`committedQ`). Quick filters (no "Status needs input"), Type, one Sort select (presets + a "By field" group, an Ascending / Descending toggle for a field sort; a pick is stored in `sort` even if it equals the default, so it survives a change of the quick filter), paging (URL `page` one-based). Closest readings: filters, type, sort and paging push history entries, only typing replaces; changing the list options (not in the URL) resets the page; the empty texts are "Nothing here yet." / "Nothing matches." / "Nothing in progress. Start a series on its page." (Currently watching with nothing else narrowing). `list-options` (stand-in and `.full`) now emits `FilterCondition[]` (the full file `hidden EQ true`); specs for both variants. `EntryService.list` and the models `ListQuery` / `ListFilter` / `ListSort` removed (nothing calls `GET /api/entries` any more; the endpoint and its backend tests stay). The spec uses `RouterTestingHarness`.
- 17.5: the list rows show "Watching · S1E6 of 9 · 13/24 episodes" (a second `matListItemLine`, `.progress`) for an entry whose `watchthroughStatus` is IN_PROGRESS, and a "Needs input" badge (`.needs-input`, `utils/field-format.hasOpenTask`: a field with a state for the entry that has `needsInput`, is not required and is MISSING). Closest readings: `GET /api/continue-watching` is only called after a search whose page has a series being watched (not on every load), a failure leaves just the plain "Watching"; an IN_PROGRESS entry missing from the continue answer also shows plain "Watching". Specs: progress line, no request without a running series, an empty answer, a failing request, task vs no-task entries, `hasOpenTask` cases.

### Session 35: step 16, trailer (opus, one session without subagents, the user's instruction)
- 16.1: design written into plan.md (Feature 7), step 16 in build-steps.md, this checklist. The user approved it on 2026-11-22 ("Yes, build it"). Closest readings in the design: the key is stored (not a URL); `include_video_language=en,null` as the language rule; only type "Trailer" counts (no teaser fallback); a frames-only CSP; export file version 4.
- 16.2: V7, `FieldType.TRAILER`, `Entry.trailer` (`trailer_key`), `service/TrailerLinks` (plain patterns, no URL parser, so the frontend util can follow it step by step), the check in `FieldStateService.prepareColumn` (400 `trailer` "Trailer must be a YouTube video link"). The export / import DTOs and `ImportMapper`'s `present` got `trailer` already here (FieldPlumbingTest needs them for every column field); 16.5 does the file version and its tests. `SearchService.convert` lists TRAILER with the text types (never reached: not searchable).
- 16.3: `append_to_response=…,videos` + `include_video_language=en,null` (client, recorder, all 14 detail stubs), `TmdbVideos`, `TmdbMapper.trailer`, `TmdbValues.trailer` (last component), `TmdbService.FIELDS`, both preview DTOs. Re-recorded live: TMDB's data had changed since the last recording (role order of two Over the Garden Wall actors), two `TmdbMapperTest` cast assertions follow it now. Five edge fixtures 990300–990304 derived from Heat; what TMDB sends is in plan.md Feature 7. `TmdbLiveTest` green with the live TMDB.
- 16.4: `SecurityConfig.headers` (CSP, `X-Frame-Options: DENY` kept, `Referrer-Policy`); before this step only Spring Security's default headers were sent (no CSP, no Referrer-Policy). `SecurityHeadersTest` lives in the `security` test package so no test names `config/`.
- 16.5: `ExportResponse.VERSION` 4, readable 1 to 4; the import checks the trailer through the create's field rules (400 `entries[1].trailer` "Trailer must be a YouTube video link"). Tests: the round trip keeps Heat's trailer, a link in a file becomes its key, a bad one rejects the import, a version 3 file still imports.
- 16.6: `utils/trailer-link.ts` (the shared cases generated from the backend's list, 53 each), models, `TMDB_PROPERTY.trailer`, `components/trailer-dialog` (the app's first Material dialog; its input is `MAT_DIALOG_DATA`, closest reading of "inputs and outputs only" for a dialog) and `services/trailer.service.ts`. Closest reading: components never import `services/` (the architecture check), so the form, the preview and the comparison screen emit the key and their pages open the overlay.
- 16.7: `components/trailer-input` (keeps the text as typed, value = the key or the raw text; Preview disabled while empty or invalid; no "unknown" box: closest reading of "set, change or clear"), the TRAILER rules in `utils/field-format.ts` (`parseInput`, `inputText`, `formatFieldValue`, `validateFieldValue`), the form / preview / comparison outputs `trailerPreview`, the add, detail and refresh pages open the overlay, the detail page's Trailer button (the trailer has no field row). Specs: trailer-input, form, preview, diff, detail page, field-format; both quick suites and the architecture check green.
- 16.8: architecture.md "Trailer (step 16)", the frontend lists, the checklist's TMDB note; plan.md "As built (step 16)". The build check flagged three CDK dialog occurrences of "hidden" (the focus trap's `type=="hidden"`, a scrollbar measurement's `visibility="hidden"`, `_ariaHiddenElements`): three narrow allowlist entries in `check-build.mjs` (framework code, the first Material dialog). Full runs: backend `./mvnw test` 571 tests, 0 failures, 5 skipped live; frontend `npm test -- --watch=false` normal 426 passed + 25 skipped, full 441 passed + 10 skipped, the architecture check and (after the allowlist) the build check green. Manual check (throwaway `spring-boot:test-run` with the live TMDB + `ng serve`, built-in browser, normal mode): Heat's preview has TMDB's trailer row, Preview plays it in the overlay, Escape removes the iframe; the created entry has a Trailer button that plays it; the edit form shows the watch link, a Vimeo link shows "Not a YouTube video link" with Preview disabled, a typed youtu.be link plays before saving and is not saved on leaving; on 8080 the headers are as designed and the browser blocks a `youtube.com` and an `example.org` frame, allows the no-cookie one. Everything stopped afterwards.
- 16.9 self-review (security headers and input validation first: no problem found there), all five findings applied (the user's choice "Apply all five"): (1) the trailer input keeps Material's fixed subscript space, so "Not a YouTube video link" no longer covers the next field's label (seen in the manual check); (2) the unused `TrailerLinks.check` removed; (3) both sides trim only characters up to U+0020 (`String.trim`, frontend `trimLink`; `FieldStateService` counts a trailer as blank the same way), shared cases for a non-breaking and an em space, 56 each; (4) `TmdbClient.VIDEO_LANGUAGES` moved to the constants; (5) the overlay is named "Trailer: <title>". Full runs: backend 573 tests, 0 failures, 5 skipped live; frontend normal 430 passed + 25 skipped, full 445 passed + 10 skipped, architecture and build check green.
- 16.10: archived step 16 and its checklist, the session note 34, future-features.md feature 3 (future-features.md now has only its header and the "Built so far" line). Not moved: the untracked `docs/prompts/` (the user's files, as in step 15).
