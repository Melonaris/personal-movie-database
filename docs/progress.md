# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** step 18.3 (tokens, dark Material theme, motion, focus ring, colour rule in the architecture check; opus, high). 18.2 (backend) is done. The design (18.1) is approved (2026-11-22; plan.md → Feature 9 "Decisions"). Still open: the user's backup of the real DB before the first start (runs V2–V7)
- **Model choice changes:**
  - Step 3: opus instead of fable (user's choice, 2026-11-17; Fable needed usage credits)
  - Step 6: opus instead of fable (user's choice, 2026-11-18)
  - Step 18: one subagent per sub-task (or a few small consecutive sub-tasks together) with the model and effort listed per sub-task in build-steps.md; the coordinator runs 18.2 to 18.15 without stopping and stops at the review 18.16 (user's choice, 2026-11-22)

## Checklist

Steps 1 to 17 (incl. 3R and R) are done; their checklists are in [progress-archive.md](archive/progress-archive.md).

### Step 18: UI restyle "Cinema night" (per sub-task)
- [x] 18.1 Design (plan.md Feature 9, build-steps.md, architecture.md), user approval and U6–U9, Q1 (opus, high)
- [x] 18.2 Backend: similar entries with posterPath, status, watching; TMDB cast profilePath (U9) (opus, medium)
- [ ] 18.3 Tokens, dark Material theme, motion, focus ring, colour rule in the architecture check (opus, high)
- [ ] 18.4 Segmented control with appearing / disappearing options; the quick filter All · Watchlist · Watching · Watched, Watching only with series, fallback All (opus, high)
- [ ] 18.5 Poster with placeholder, clipped text, status pill, progress track (opus, high)
- [ ] 18.6 Library rows and cards, list / card switch after the quick filter, "Needs input" badge removed (opus, high)
- [ ] 18.7 Top bar, More menu, badge, search row (sonnet, high)
- [ ] 18.8 Add dialog shell, Title, TMDB and error screens (opus, high)
- [ ] 18.9 Check step (rating empty = Unknown, four-line description, cast photo popover) (opus, high)
- [ ] 18.10 Preview step, Create moved there, U7: Watching for series only with season / episode (S1E1 default), create then start (opus, high)
- [ ] 18.11 Add by hand, matching the TMDB path (rating Unknown, Watching for series with season / episode) (sonnet, high)
- [ ] 18.12 Tasks page and Quick fill, filter bar removed (sonnet, high)
- [ ] 18.13 Other pages (sonnet, medium)
- [ ] 18.14 Phone layout, reduced motion, contrast pass (sonnet, high)
- [ ] 18.15 Manual check on a throwaway run (opus, medium)
- [ ] 18.16 Review file, user picks the findings (opus, high)
- [ ] 18.17 Approved review waves applied (per wave)
- [ ] 18.18 Docs as built, full suites, archive (sonnet, medium)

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

- **Session 39 (step 18.2, backend; opus, medium):** `GET /api/entries/similar` items carry `posterPath`, `status` (absent when none) and `watching` (`SimilarEntry`, both response records; the import preview's duplicates get them too, same record); `posterPath` / `status` from the trigram projection and the TMDB-id spec. Closest reading of "the watching flag joins through the entry": one `WatchthroughRepository.statuses(ctx, ids)` call over the found ids (`entryVisibleTo`), the same for both paths, instead of a subquery in the native query (`EntryService` now takes `WatchthroughRepository`). `TmdbCastMemberDto.profilePath` (mapped by MapStruct from `TmdbValues.CastMember`). Tests: `DuplicateCheckTest` (new properties on both paths and in both modes; a hidden series being watched is never found in normal mode), `CastTest` (photo path in the normal and full preview and diff; absent for an adult-flagged member: a test-only WireMock stub, movie 990210 = a copy of 935 with George C. Scott flagged adult, removed after the test, since no fixture has an adult cast member in its first 20; the old "no photos in the picking list" assertion dropped as superseded by U9), `HiddenModeLeakTest` (Pacino's photo path never in the normal preview or diff, Rollins' is; full has Pacino's). Frontend models `SimilarEntry` (+ `posterPath?`, `status?`, `watching`) and `TmdbCastMember` (+ `profilePath?`), spec fixtures updated.
- **Session 38 (step 18.1, design approved; opus, high):** the user approved the design on 2026-11-22 and answered the decisions; recorded in plan.md Feature 9 ("Decisions" replaces "Decisions pending approval"), Features 1, 4, 5 and D3, Watch status, Feature 8, build-steps.md 18.1–18.15, architecture.md. U6: dark only, light-ready as a rule (colours only as tokens, the theme reads them). U7: Watching when adding is series only and not shown for movies; create with Watchlist, then start. Quick filter All · Watchlist · Watching · Watched, Watching only when series are shown (fallback All); the Check status Watchlist · Watching · Watched (fallback Watchlist); the segmented control's appear / disappear animation; the view switch directly after the filter. Q1: the filter row scrolls sideways. U8: an empty rating in the add flow is Unknown. U9: a photo popover per actor, `profilePath` in the TMDB cast (18.2). Contrast fixes and the four-line description approved. Closest readings: the option flag is named `present` (not `collapsed`); an actor without a profile path gets no photo button; 18.9 builds the status control without Watching, 18.10 makes it present for series.
  - **Further decisions (same day):** U7 starts the watchthrough at S1E1 by default, Season and Episode inputs (only with Watching) overwrite it, validated like the watchthrough progress and sent as `currentSeason` / `currentEpisode`; Add by hand matches the TMDB path (rating Unknown, the status control with Watching for series, the same start); no handling for old `watching` + movie URLs (only the live fallback); the cast photo at phone width is a modal overlay with × (backdrop and Escape close it, focus back to the icon); step 18's coordination recorded under "Model choice changes". Closest reading: the season / episode inputs sit in the status row below the control, validated against the Check step's seasons when its switch is on.
- **Session 37 (step 18.1, design; opus, high):** wrote the design of the "Cinema night" restyle from `docs/prompts/feature-ui-restyle.md` (now tracked): plan.md Feature 9 (tokens, contrast, effects, library, add dialog with Title · TMDB · Check · Preview and Add by hand, Tasks page, other pages, backend check, pending decisions), Feature 4's add flow and Feature 8's outdated text replaced, small updates in Watch status, Feature 1 (tasks UI), Feature 5 (cast in the Check step), Features 6 and 7 (composer and trailer rows); build-steps.md step 18 (18.1–18.18); architecture.md (planned components and the Check / Preview structure). Findings: the list entries already carry `posterPath` and `rating`, the episode and progress come from `GET /api/continue-watching`, genre suggestions are session-filtered, the start-watchthrough call exists; **missing**: the duplicate check's `posterPath` and `status` (18.2) and, for the spec's greyscale cast photos, TMDB's `profilePath` in the preview cast (U9); `mat-slide-toggle` can't be used (its CSS has `--mat-slide-toggle-hidden-track-*`, which the build check rejects), so the take switch is an own `role="switch"` component; contrast: the placeholder `#6f6c63` (3.2–3.5:1) and the control borders (1.3–1.4:1) fail AA, the card's rating badge at `.55` fails over bright posters; fixes proposed. `hasOpenTask` and `describeEntry` are used only by the library. Nothing built; waiting for the user's approval and answers to U6–U9 and Q1.

All notes (sessions 1 to 36) are in [progress-archive.md](archive/progress-archive.md).
