# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** step 20 (director and creator, plan.md Feature 11): 20.1 to 20.9 done; 20.10 `[~]`: the self-review's findings are listed in the Session 68 note, **waiting for the user's pick** (apply the picked ones, all suites green), then 20.11 (manual check on the demo) and 20.12 (archive). Step 19 (demo mode) is done: 19.0 to 19.8 ticked, the manual check passed and the real services were untouched (Session 66). Still open: the user's backup of the real DB before the first start (runs V2–V8); one observation of 19.8 (the demo builds' bundle is 534 kB; the login-button wrap is fixed, Session 67), see the Session 66 note
- **Model choice changes:**
  - Step 3: opus instead of fable (user's choice, 2026-11-17; Fable needed usage credits)
  - Step 6: opus instead of fable (user's choice, 2026-11-18)
  - Step 18: one subagent per sub-task (or a few small consecutive sub-tasks together) with the model and effort listed per sub-task in build-steps.md; the coordinator runs 18.2 to 18.15 without stopping and stops at the review 18.16 (user's choice, 2026-11-22)
  - Step 19: one subagent per sub-task (or a few small consecutive sub-tasks of the same model together) with the model and effort listed per sub-task in build-steps.md: opus, high for 19.1 to 19.3; sonnet, medium for 19.4 to 19.7; 19.8 by the coordinator (the user's prompt, 2026-11-23)

## Checklist

Steps 1 to 19 (incl. 3R and R) are done; their checklists are in [progress-archive.md](archive/progress-archive.md).

### Step 20: Director and creator (opus, high)
- [x] 20.1 Design in plan.md (Feature 11), build-steps.md, this checklist (approved by the user, 2026-11-23)
- [x] 20.2 Database and model (V8, `filmmaker`, `entry_director`, `entry_creator`, repository, `filmmakerVisibleTo`)
- [x] 20.3 The REFERENCE_LIST fields `director` / `creator`, request and response, `GET /api/filmmakers`
- [x] 20.4 Search
- [x] 20.5 TMDB directors and creators, preview and diff, `tmdbDirectorIds` / `tmdbCreatorIds`
- [x] 20.6 Export and import, file version 5
- [x] 20.7 Demo seed version 5
- [x] 20.8 Frontend (widget, detail, query, Check row with at most two ticked, comparison row)
- [x] 20.9 Docs and full runs
- [~] 20.10 Self-review; the user picks the fixes (findings listed, waiting for the user's pick)
- [ ] 20.11 Manual check on the demo
- [ ] 20.12 Archive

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

- **Session 68 (step 20.2 to 20.10, opus, high):** 20.2 to 20.9 built and committed one commit each (`step 20.x: ...`); one interruption (rate limit) after 20.2's code, resumed from the working tree, nothing lost. Full runs at 20.9: ./mvnw test 616 tests, 0 failures (6 skipped); ./mvnw test -Pdemo 656 tests, 0 failures (10 skipped); npm test -- --watch=false green (normal, full and demo spec variants; both builds and the build check; the demo builds and check:build:demo; initial bundle 450.01 kB). The real services were never started; no fixture re-recorded (every TV fixture already has `created_by`); the TMDB token is in no tracked file.
  - **Closest readings** (all in plan.md Feature 11 → "As built (step 20)"): a new `FieldKind.REFERENCE_LIST`; error keys are field keys (`director`, also for "unknown" and "send either", where the plan wrote `unknownFields` / `directors`); TMDB ids keep the order sent; a changed list is cleared and flushed before the new rows (`@OrderColumn` vs. the primary key); the suggestions are a fourth `LabelKind` (`filmmaker`); the `reference-list` widget is `label-chips` with `reorderable`; the tests the build step named in `FieldControllerTest` / `SearchControllerTest` / `SearchServiceTest` / `TmdbApiTest` / `TmdbAdultTest` are in `FilmmakerTest` (fields shape, writes, search, preview in both modes, TMDB ids), `TmdbDiffTest` (diff), `TmdbMapperTest` (603 / 1399 as hand-built records), `HiddenModeLeakTest` and `ExportImportTest`.
  - **20.10 self-review (read-only, nothing applied; the user picks):**
    1. *Hidden mode, informational.* `FilmmakerService.link` (like `ComposerService.link`) backfills `tmdb_person_id` from normal mode on a filmmaker that only hidden or trashed entries name (a TMDB id linking a hand-typed name). Normal mode learns nothing beyond residual risk 6's spelling, but a normal-mode write changes a row only full mode can see. Fix: none needed (document it under residual risk 6), or skip the backfill unless `filmmakerVisibleTo` holds. Severity: low.
    2. *Robustness.* `EntryRequest.directors` / `creators` have no Bean Validation bound: a huge list is trimmed and de-duplicated in memory before the "at most 20" error (only the request body limit stops it). Fix: `@Size(max = 200)` on both lists and both TMDB id lists, message like `addCast`'s. Severity: low.
    3. *Cleanup.* `EntrySpecs.hasDirector` / `hasCreator` are unused (the search calls `namesFilmmaker` with the list name); architecture.md names them. Fix: remove them (or call them from `SpecificationBuilder.filmmakers` by field key). Severity: low.
    4. *Duplication.* The director / creator key → list mapping exists three times: `FilmmakerService.ListField`, `FieldStateService.filmmakers(entry, key)` and `TmdbService.diff` (`series ? ... : ...`). Fix: `FieldStateService` uses `FilmmakerService.ListField.of(key).list` (package-private) or a small shared helper. Severity: low.
    5. *Naming.* `FieldMetadata.labelCollection()` now also serves REFERENCE_LIST fields (`directors`, `creators`), which aren't labels. Fix: rename to `collection()` (touches step 6/7 callers). Severity: low.
    6. *Determinism.* `ImportService.validateLists` iterates `Map.of("directors", ..., "creators", ...)`, whose order is unspecified, so the order of these error keys in a 400 can vary between runs. Fix: a `List.of` of pairs or a `LinkedHashMap`. Severity: low.
    7. *Frontend duplication.* `tmdb-check` and `tmdb-diff` each have the same candidate / ticked code (`candidatesOf`, `tickedOf`, `isTicked`, `setTicked`, `checkboxEvent`, `firstTwo` / `startTicked`, about 40 lines). Fix: `utils/filmmaker-ticks.ts` with pure functions (first two, already named, toggle, ids in TMDB order) and specs. Severity: low.
    8. *Frontend UX.* Switched off, the Check step's Director / Creator chips show no placeholder (the other rows show TMDB's value as the placeholder); `CheckRow.placeholder` is computed for the row but `label-chips` has no `placeholder` input. Fix: a `placeholder` input on `label-chips` (TMDB's names joined by commas while empty). Severity: low.
    9. *Style.* `EntryInput`'s and `ImportFile` / `ImportedEntry`'s canonical constructors use fully qualified `java.util.Collections` / `ArrayList` (null-tolerant copies, because a name list may hold a null the validation reports), and `HiddenModeLeakTest` uses a fully qualified `tools.jackson.databind.JsonNode`. Fix: imports, and one shared `nullTolerantCopy` helper. Severity: cosmetic.
    No finding breaks a CLAUDE.md or architecture.md rule: every new query composes `filmmakerVisibleTo` or goes through an entry the session sees; the link-only methods are ArchUnit-checked; no `hidden` property, no 403, no "already exists"; `GET /api/filmmakers` is in the generic leak test with a filmmaker of only a hidden and of only a trashed entry; the create and update with the four new properties are in `WRITE_ENDPOINT_TESTS` (residual-risk-6 test); the build check is green.

- **Session 67 (step 19 fix, opus):** demo login buttons stay in one row: `.demo-buttons` in `login-extras.component.demo.scss` is a 3-column grid (`minmax(0, 1fr)`), compact padding, 12px text, labels may wrap inside a button instead of overflowing; only that file changed. Layout reasoned from CSS, not checked in a browser (coordinator verifies in the demo).
- **Session 66 (step 19.7 docs, 19.8 recorded, archive; sonnet, medium):** docs only (no code, no test run). commands.md "Demo mode" (start, stop, fresh data, passwords, TMDB, the three demo test commands, adding a helper); plan.md Feature 10 and architecture.md "Demo build" as built (status lines dropped, "As built (step 19): closest readings" in plan.md); CLAUDE.md: the demo as a way to check by hand and the rule that demo code goes only into demo files. Step 19 archived (description, checklist, notes 58 to 65, the prompt `feature-demo-mode.md` moved to `archive/prompts/`).
  - **19.8 manual check (coordinator, 2026-11-23), passed.** Before: `pmdb-app` Up 3 hours, `pmdb-db` Up 15 hours (healthy), volume `pmdb-pgdata`. `docker compose --profile demo up -d --build db-demo app-demo` built and started only the two demo containers; the guard passed with `docker/demo.env`; the log said "Demo data seeded.". Login page: "Demo" label, three buttons, credentials box. Unauthenticated: "Wrong password."; after six clicks "Too many failed attempts. Try again in a minute.". Normal: library, Tasks badge 18, API 130 live entries, 9 in the trash, 16 tags, no `hidden` property in any response. Demo menu → Log out → login page. Full (hidden): Tasks 23, the "Only hidden" filter visible, 154 entries, 12 in the trash, 21 tags, `hidden` in responses. One entry trashed (153), Demo menu → Reset data → 154 / 12 again, still logged in. Expire session → login page, API 401. One entry trashed (153), then `docker compose --profile demo restart db-demo app-demo` → "Demo data seeded." again, the old session 401, 154 / 12 after a new login (fresh database). The demo containers were stopped and removed; afterwards `pmdb-app` Up 3 hours, `pmdb-db` Up 15 hours (healthy), `pmdb-pgdata` present: the real services were untouched.
  - **Observations, not fixed.** (1) In a narrow window (about 800 px pane) the three login buttons wrap onto two rows (Normal, Full (hidden) / Unauthenticated); the plan says one row; at desktop width not verified. (2) The demo builds' initial bundle is 534 kB (budget warning at 500 kB; the real builds are unchanged at 449.86 kB) because the Demo menu loads Material's menu eagerly; accepted for a demo.
  - **Closest readings.** Collected in plan.md Feature 10 → "As built (step 19): closest readings". CLAUDE.md is edited by this sub-task as asked (the coordinator owns it; the two additions are the ones the prompt listed).

All notes (sessions 1 to 65) are in [progress-archive.md](archive/progress-archive.md).
