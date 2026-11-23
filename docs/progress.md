# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** step 19 (demo mode): 19.1 done (frontend demo configurations, slots, checks). Next: 19.2 (backend demo source folder, opus, high). Still open: the user's backup of the real DB before the first start (runs V2–V7)
- **Model choice changes:**
  - Step 3: opus instead of fable (user's choice, 2026-11-17; Fable needed usage credits)
  - Step 6: opus instead of fable (user's choice, 2026-11-18)
  - Step 18: one subagent per sub-task (or a few small consecutive sub-tasks together) with the model and effort listed per sub-task in build-steps.md; the coordinator runs 18.2 to 18.15 without stopping and stops at the review 18.16 (user's choice, 2026-11-22)
  - Step 19: one subagent per sub-task (or a few small consecutive sub-tasks of the same model together) with the model and effort listed per sub-task in build-steps.md: opus, high for 19.1 to 19.3; sonnet, medium for 19.4 to 19.7; 19.8 by the coordinator (the user's prompt, 2026-11-23)

## Checklist

Steps 1 to 18 (incl. 3R and R) are done; their checklists are in [progress-archive.md](archive/progress-archive.md).

### Step 19: Demo mode
- [x] 19.0 Design approved by the user 2026-11-23: Z1 tmpfs; Z2 passwords, the wrong password and the demo DB credentials as text, plus the buttons
- [x] 19.1 Frontend demo configurations, slots, architecture and build check rules (opus, high)
- [ ] 19.2 Backend demo source folder, Maven profile, Dockerfile demo target, ArchitectureTest and leak test coverage (opus, high)
- [ ] 19.3 Startup guard, no demo in the real jar and builds (opus, high)
- [ ] 19.4 Compose services `db-demo` / `app-demo`, `docker/demo.env` (sonnet, medium)
- [ ] 19.5 Seed export file, seeding and reset, import test (sonnet, medium)
- [ ] 19.6 Login buttons and the Demo menu (sonnet, medium)
- [ ] 19.7 Docs (sonnet, medium)
- [ ] 19.8 Manual check with the demo (coordinator)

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

- **Session 60 (step 19.1; opus, high):** `angular.json` `demo` / `full-demo` build configurations and a `demo` test configuration (`development,demo`). Checked: `production,full,demo` drops the full files (no "Only hidden" in its output), so `full-demo` repeats the full list. The slots `login-extras`, `shell-extras`, `services/shell-extras.service`, `testing/extras-variant` (stand-ins plus demo files; the demo components show only the "Demo" label). npm scripts; `check-architecture.mjs` and `check-build.mjs` rules; the self-test `scripts/check-scripts.test.mjs` (20 cases, in `pretest`). Closest readings: (1) the demo variant's spec cases live in `<name>.demo.spec.ts` files (`describe.runIf(EXTRAS_BUILD)`), which count as demo files for the marker rule only; shared specs have no demo marker. (2) `ShellExtrasService.run` returns `Promise<void>`, and the demo service already has the three helpers (reset, logout, expire) with a spec, so 19.6 adds only the menu and buttons. (3) `login-extras` sits between the heading and the `<form>` (above the password field, outside the form). (4) The architecture check's stand-in comments point to architecture.md → "Frontend", since a stand-in must not name the demo. (5) `--demo` warns "allowlist entry no longer needed" for `Full (hidden)` until 19.6 adds the button. `npm test -- --watch=false` green: architecture check (197 files), self-test 20/20, normal 780 passed + 35 skipped, full 796 + 19, demo 783 + 32, both real builds plus build check (no demo marker), both demo builds plus `--demo`. `docs/future-features.md` has uncommitted edits from the user, left untouched.
- **Session 59 (step 19 design; coordinator, opus):** from `docs/prompts/feature-demo-mode.md`. Design written (plan.md Feature 10, architecture.md "Demo build", build-steps.md step 19), nothing built. Adjustment to the prompt: two demo Angular configurations, `demo` and `full-demo`, because Angular replaces (does not merge) `fileReplacements` when configurations are combined; the architecture check proves `full-demo` = full + demo. Sub-task split as in the prompt, reordered so the seed (with the reset endpoint) comes before the login buttons and the menu, plus 19.8 for the manual check. Waiting for approval and Z1 / Z2.
- **Session 58 (step 18.18, docs as built, full suites, archive; sonnet):** review wave 4 (R93–R95) applied; plan.md and architecture.md no longer say "planned" or "being built" for step 18; one dev server at a time noted in commands.md and CLAUDE.md. Step 18 (checklist, notes, description, review file, prompt) archived. Full suites green: backend `./mvnw test` 583 tests, 0 failures, 5 skipped; frontend `npm test -- --watch=false`: architecture check (183 files), normal 772 passed + 29 skipped, full 788 passed + 13 skipped, both production builds, build check (43 normal and 43 full files, 24 only in full).

All notes (sessions 1 to 57) are in [progress-archive.md](archive/progress-archive.md).
