# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** step 22 (Actors page, plan.md Feature 13), sub-task 22.6 (read-only review; the user picks the findings). 22.1 to 22.5 are done (Session 78). Still open: one observation of 19.8 (the demo builds' bundle is 536 kB since step 22, accepted).
- **Model choice changes:**
  - Step 3: opus instead of fable (user's choice, 2026-11-17; Fable needed usage credits)
  - Step 6: opus instead of fable (user's choice, 2026-11-18)
  - Step 18: one subagent per sub-task (or a few small consecutive sub-tasks together) with the model and effort listed per sub-task in build-steps.md; the coordinator runs 18.2 to 18.15 without stopping and stops at the review 18.16 (user's choice, 2026-11-22)
  - Step 19: one subagent per sub-task (or a few small consecutive sub-tasks of the same model together) with the model and effort listed per sub-task in build-steps.md: opus, high for 19.1 to 19.3; sonnet, medium for 19.4 to 19.7; 19.8 by the coordinator (the user's prompt, 2026-11-23)

## Checklist

Steps 1 to 21 (incl. 3R and R) are done; their checklists are in [progress-archive.md](archive/progress-archive.md).

### Step 22: Actors page (opus, high)
- [x] 22.1 Design (plan.md Feature 13, build-steps, checklist)
- [x] 22.2 Backend: `GET /api/people/browse`
- [x] 22.3 Frontend page
- [x] 22.4 Context menu, picture dialog and the full-build slots
- [x] 22.5 Docs and full runs
- [ ] 22.6 Review and approved fixes
- [ ] 22.7 Manual check on the demo
- [ ] 22.8 Archive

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

- **Session 79 (step 22.6, coordinator):** review `docs/review-2026-11-25-actors-page.md` (33fd5f7, R114 to R122; hidden mode holds, no doc findings). The user picked waves 2 to 5 in full, R121 (b): cards read the mark like the rows, and R122: keep the snack bar's auto-dismiss but at 15 s instead of 8. Applied in order: wave 2 by one subagent (opus, high), then waves 3 to 6 by one subagent (sonnet, medium).
- **Session 78 (steps 22.2 to 22.5, opus, high):** the Actors page built. 22.2: `GET /api/people/browse` (`PersonController.browse` → `PersonService.browse(ctx, PersonBrowseQuery)` → the fragment `PersonAggregates` / `PersonAggregatesImpl`: one grouped Criteria query over `Person` × `CastRole join entry` with `ownerVisibleTo` and `linkedPersonVisibleTo` (= `castVisibleTo`), `count(distinct entry)`, `max(case entry.hidden)` for `hasHiddenEntries`, its count query, and `liveEntriesOf` for `latest`, picked in the person page's order (`PersonService.newestFirst`, now shared); DTOs `PersonListItemResponse` / `FullPersonListItemResponse` / `LatestEntryResponse`; `CastSpecs.hiddenOrOnHiddenEntry` for Only hidden; tests `PersonBrowseTest` (11) and `HiddenModeLeakTest` (`SAMPLE_QUERY` + `theActorsPageListsAndCountsOnlyWhatNormalModeCanSee`). 22.3: `/people` (`pages/people/`), the top-bar link Actors (link padding 6 px at 599 px, 4 px at 399 px), `utils/people-query.ts`, `components/person-item`, `clipped-text`'s `highlight` (`utils/highlight.ts`, `<mark>`, tokens `--pmdb-mark-*`), `PersonService.browse`. 22.4: `components/picture-editor` (moved out of `person-picture`, which uses it inline as before) and `components/picture-dialog`; one page-level `mat-menu` (`person-menu`) on a fixed anchor, opened by right-click, long-press (500 ms), ⋮ and the menu key / Shift+F10; `MatSnackBar` with Undo; the slide-out under No picture yet (`--pmdb-move-row-leave`, `LEAVE_MS` 300); focus back to ⋮ / the row / the search; the global `.pmdb-chip`; icon `more_vert`; the full slots `person-mark`, `people-list-options`, `person-menu-options` in `fileReplacements` of `full` and `full-demo`. 22.5: architecture.md ("Actors page (step 22)", the slots in "Normal and full build", the fragment), plan.md (Feature 13 "As built (step 22)", the top bar line of Feature 8, Key files). Closest readings (all in plan.md → Feature 13 "As built (step 22)"): `sort` ignoring case; full-mode `hidden=false` lists unmarked actors (the list's rule); URL `page` one-based; `alt=""` on list pictures; "Latest" hidden at 479 px; the Hidden menu item is the page's `mat-menu-item` with the slot supplying option and content (Material's menu keyboard only reaches items of its own template); the list options slot exports three functions with the component (URL parameter, request parameter, the word "hidden" for the texts); the snack bar needed one build-check allowlist entry (`MatSnackBarContainer._animationState` "hidden", framework code like step 16's dialog entries); cards keep the name "<name>, 12 entries" so the mark is not read there. Test counts at the end: backend `./mvnw test` 656 (6 skipped), `./mvnw test -Pdemo` 697 (10 skipped); frontend `npm test` 896 / 919 / 908 passed (normal / full / demo variants), both build checks passed (normal initial 452 kB; demo initial 536 kB, was 534, still only the accepted warning). Next: 22.6 (review, the user picks the findings).
- **Session 77 (step 22.1, coordinator):** future feature 6 (Actors page) planned with the user: sort by name and by entry count, pages like the library, lazy-loaded pictures, a No picture yet filter, and the picture set from the list through a context menu (the user's wording; the full-mode list of actors without entries was not picked). A clickable prototype (a claude.ai artifact with sample data) was approved as it is ("Looks good, finalize"), which also settles the top-bar link Actors, the "Latest: <title> (<year>)" line, the count badge on cards, the row sliding out of the filtered list, and name sort by the name as written (first name). Design in plan.md Feature 13, step 22 in build-steps.md. Closest readings in the design: a new `GET /api/people/browse` instead of widening the suggestion endpoint (its answer is a plain list); full mode lists only actors with a role on a live entry; the picture editor of `person-picture` is moved into its own component so the dialog reuses the rules; the menu's Hidden item is a new full-build slot. Then four more prototype rounds, approved ("Yes, update the plan"): no "Open actor" menu item; person-page entries open `/entries/:id` (as since D1, a page, not an overlay); full-mode marks after the name: the amber eye for a hidden actor ("Hidden" / "Hidden, has hidden entries") and a muted eye for a not-hidden actor with at least one hidden entry ("Has hidden entries"); a cut name keeps the mark visible and shows the full name in a tooltip; counts stay one total (the split count was not picked); an Only hidden chip in the full build next to No picture yet, combinable, listing every marked actor (backend: full-only `hasHiddenEntries` and `hidden=true`, ignored in normal mode). The muted mark is on the Actors page only; the person page and the entry page's cast keep `item-badge`'s eye (the user's decision: "Actors page only").
- **Session 76 (step 21.12, coordinator):** step 21 archived (description, checklist, notes 71 to 75, the step's review notes, the review file, future feature 5).

All notes (sessions 1 to 75) are in [progress-archive.md](archive/progress-archive.md).
