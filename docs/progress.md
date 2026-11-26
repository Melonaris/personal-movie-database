# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** step 23, Entry ranking (plan.md Feature 14, build-steps.md; planned 2026-11-26). It replaces the manual rating. 23.0 and 23.1 are done (the manual rating is removed: `V10__drop_rating.sql`, code, demo seed, frontend, docs; 2026-11-26). Next is **23.2**, the data model (`V11__ranking.sql`) and the eligible-entry query. Step 22 (Actors page, plan.md Feature 13) is done: 22.1 to 22.8 ticked, the manual check on the demo passed (Session 82, follow-up in Session 83). Still open: one observation of 19.8 (the demo builds' bundle is 536 kB since step 22, accepted). Next features are in future-features.md (only when the user picks one).
- **Model choice changes:**
  - Step 3: opus instead of fable (user's choice, 2026-11-17; Fable needed usage credits)
  - Step 6: opus instead of fable (user's choice, 2026-11-18)
  - Step 18: one subagent per sub-task (or a few small consecutive sub-tasks together) with the model and effort listed per sub-task in build-steps.md; the coordinator runs 18.2 to 18.15 without stopping and stops at the review 18.16 (user's choice, 2026-11-22)
  - Step 19: one subagent per sub-task (or a few small consecutive sub-tasks of the same model together) with the model and effort listed per sub-task in build-steps.md: opus, high for 19.1 to 19.3; sonnet, medium for 19.4 to 19.7; 19.8 by the coordinator (the user's prompt, 2026-11-23)

## Checklist

Steps 1 to 22 (incl. 3R and R) are done; their checklists are in [progress-archive.md](archive/progress-archive.md).

### Step 23: Entry ranking
- [x] 23.0 Saved searches using `rating` counted on the real database (coordinator, with the user's OK): **0 of 0** saved searches, so 23.1 needs no saved-search migration. The real database is at V9, and 99 entries have a manual rating, which V10 will drop (the user should take a backup before the first run).
- [x] 23.1 Manual rating removed (V10, code, demo seed, frontend, docs)
- [ ] 23.2 Data model V11 and the eligible-entry query
- [ ] 23.3 Ranking service (Glicko-1, picking, score, certainty)
- [ ] 23.4 Round token and endpoints, hidden-mode tests
- [ ] 23.5 Scores in responses, rank sort
- [ ] 23.6 Export, import and demo seed with rounds
- [ ] 23.7 Ranking overlay
- [ ] 23.8 Triggers and score display
- [ ] 23.9 Docs, full suites, demo check, self-review

## Review notes
Found by the self-reviews, not fixed there because they touch code outside the reviewed step or need a design decision. For the later full review.

- **Step 20 (self-review 20.10):**
  1. `ComposerService.link` has the same behaviour as finding 1 of 20.10: linking a TMDB composer by name to a hand-typed composer that only hidden or trashed entries name fills in its `tmdb_person_id` from normal mode. Kept for the same reason as the filmmakers' (skipping it would be visible in normal mode, plan.md Feature 3, residual risk 6); left unchanged by the user's decision (2026-11-24).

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

- **2026-11-26 (step 23.1, remove the manual rating):** `V10__drop_rating.sql` (unknown markers, `field_definition` row, `entry_rating_check`, column) landed in one commit with the backend removal (`Entry`, `FieldStateService`, `EntryInput`, `EntryRequest`, the response and export / import DTOs, `ImportMapper`, the `EntryField` Javadoc example now a hypothetical `budget`). No saved-search migration (23.0 found none). Export file version unchanged (6; the new one comes in 23.6). Demo `seed.json`: ratings and `"rating"` in `unknownFields` removed (same version). Frontend: the rating row and decision U8 are gone entirely (`UNKNOWN_WHEN_EMPTY` / `unknownWhenEmpty`, `value-or-unknown`'s `emptyIsUnknown` input and its `#control` refs), the rating in the Preview card and summary, the card and row rating badge (`entry-card`, `library-item`), `Entry.rating` / `EntryRequest.rating`; the `star` icon left `icon_names` (no other user; the FILL axis stays for the Tasks done mark); the library's rating sort needed no code (sort options come from `/api/fields`). Specs that used the rating as a generic NUMBER field now use a hypothetical `COPIES` test field (`testing/test-fields.ts`, like `FAVORITE`). **Closest reading:** an older export names `rating` not only as a property (ignored like any unknown one, plan.md) but also in `unknownFields` (most rated-unknown entries, U8), which the field rules would refuse with "unknown field"; `ImportMapper.REMOVED_FIELDS` drops it there, so older files still import (`ExportImportTest.anOlderFileWithRatingsStillImports`); recorded in plan.md Feature 1 "Removing a field" and Feature 14. `RatingMigrationTest` (step 7's V3 demo, which needs the rating in code) became `DropRatingMigrationTest`: a V9 database with rated, unknown-rated and unrated entries, then the app starts and applies V10 (column, check, row and markers gone, only the other fields' tasks left, both modes). Step 7's "adding a field gives every entry a task" now has no end-to-end migration test of its own (the computed-task logic is covered by `TaskService` / `FieldStateService` tests). Docs: plan.md (data model, Feature 1 example and "Removing a field", tasks, U8 marked removed, add flow, library rows and cards, contrast token, test data, Feature 14, build order step 7 and the verification line as history) and architecture.md (API shape, add flow and library notes, the field checklist's example now `budget`). `DemoSeedTest.TASKS` 23 → 21 (two visible demo entries only missed the rating; hidden tasks still 5). Tests: full backend with `-Pdemo` (702 tests; the 3 demo task-count failures fixed and their classes re-run green) and full frontend (three spec runs, both build checks) green.

- **2026-11-26 (add flow: Last watched with Watched, the user's request, not a numbered step):** adding a movie or series as Watched (Check step and Add by hand) now shows a required "Last watched" date (`components/last-watched`), 1 January 2000 by default, matching the user's backfill of watched titles without a log. Design choice: **one call**, the create request carries `lastWatchedOn` and `EntryService.create` logs it in the same transaction (movie: one watch event; series: one FINISHED watchthrough with only `finished_on`, no start day or progress), because the existing watchthrough calls can't make a finished watchthrough without a start day and two or three calls could leave an entry Watched without its log. `lastWatchedOn` is only accepted with the status WATCHED (400 `lastWatchedOn` otherwise) and ignored on PATCH. No new endpoint (`POST /api/entries` is already in `HiddenModeLeakTest`). The Preview's summary shows "Last watched". Edit form and the entry page's status change unchanged. plan.md ("Watch status", Feature 4 and 9 add flow, Feature 9 Backend) and architecture.md (component list) updated.
- **Session 83 (steps 22.7 follow-up and 22.8, coordinator):** the user asked to check the top bar before archiving. Throwaway run (`./mvnw spring-boot:test-run` plus `npm start`, 12 imported bare entries for a two-digit Tasks badge, one actor added by hand): the **real normal build fits at 375 px** (bar 375 px wide, no sideways scroll, Logout ends at 367 px; tight: More's arrow touches Logout). So observation 1 of Session 82 is the **demo builds only** (the DEMO badge and Demo menu add about 150 px; it overflowed before step 22 too): added to future-features.md "To do". Observation 3 did not reproduce: opening the picture dialog from the menu with the keyboard puts the focus on its URL field, and Escape returns it to the actor's ⋮ button (Session 82 had read the focus while the browser pane was not focused). Observation 2 stays: "Use TMDB photo" is covered by the specs only (the demo's TMDB paths are made up). Afterwards the throwaway backend, the dev server and the Testcontainers database were stopped (ports 8080 and 4200 free, no `pmdb` container, `pmdb-pgdata` untouched). 22.8: step 22 archived (description, checklist, notes 76 to 82, the review file, future feature 6).

All notes (sessions 1 to 82) are in [progress-archive.md](archive/progress-archive.md).
