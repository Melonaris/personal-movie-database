# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** step 21 (studio and network, plan.md Feature 12), sub-task 21.10 (read-only review of the feature, then the user picks the findings). 21.2 to 21.9 done (V9, entities, repositories, visibility specs, fields, `studios` / `networks` in the requests and responses, `GET /api/studios|networks`, `PATCH /api/studios|networks/{id}` full only). Still open from before: the user's backup of the real DB before the first start (runs V2–V9); one observation of 19.8 (the demo builds' bundle is 534 kB, accepted).
- **Model choice changes:**
  - Step 3: opus instead of fable (user's choice, 2026-11-17; Fable needed usage credits)
  - Step 6: opus instead of fable (user's choice, 2026-11-18)
  - Step 18: one subagent per sub-task (or a few small consecutive sub-tasks together) with the model and effort listed per sub-task in build-steps.md; the coordinator runs 18.2 to 18.15 without stopping and stops at the review 18.16 (user's choice, 2026-11-22)
  - Step 19: one subagent per sub-task (or a few small consecutive sub-tasks of the same model together) with the model and effort listed per sub-task in build-steps.md: opus, high for 19.1 to 19.3; sonnet, medium for 19.4 to 19.7; 19.8 by the coordinator (the user's prompt, 2026-11-23)

## Checklist

Steps 1 to 20 (incl. 3R and R) are done; their checklists are in [progress-archive.md](archive/progress-archive.md).

### Step 21: Studio and network
- [x] 21.1 Design (plan.md Feature 12, build-steps, checklist)
- [x] 21.2 Database and model
- [x] 21.3 Fields and API
- [x] 21.4 Search
- [x] 21.5 TMDB
- [x] 21.6 Export and import (v6)
- [x] 21.7 Demo seed
- [x] 21.8 Frontend
- [x] 21.9 Docs and full runs
- [ ] 21.10 Review and approved fixes
- [ ] 21.11 Manual check on the demo
- [ ] 21.12 Archive

## Review notes
Found by the self-reviews, not fixed there because they touch code outside the reviewed step or need a design decision. For the later full review.

- **Step 21 (noted while building, for the review 21.10):**
  1. `StudioRepository` and `NetworkRepository` are copies of `GenreRepository` (only the visibility spec and the TMDB id attribute differ); a generic `@NoRepositoryBean` base would need the ArchUnit rules (owner names in `LINK_ONLY_CALLERS`, `GUARDED_REPOSITORIES`) to follow calls through it.
  2. `utils/company-ticks.ts` repeats `utils/filmmaker-ticks.ts` for `tmdbId` instead of `tmdbPersonId` (and the first instead of the first two); a generic version over an id accessor would touch step 20's components and specs.
  3. Genres still have their own code path in `LabelService` (`setGenres`, `genreFor`, `importedGenre`) next to the generic `CompanyKind` one for studios and networks; genres could move onto it with a `tmdbGenreId` accessor.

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

- **Session 73 (step 21.2 to 21.9, subagent):** 21.2: `V9__studio_network.sql`, `Studio` / `Network` (interface `CompanyLabel`: a `Label` with a `tmdbId`, Java attribute `tmdbId` on the columns `tmdb_company_id` / `tmdb_network_id`), `Entry.studios` / `networks`, `LabelKind.STUDIO` / `NETWORK`, `StudioRepository` / `NetworkRepository` (copies of `GenreRepository`), `VisibilitySpecs.studioVisibleTo` / `networkVisibleTo` / `studioHiddenFrom` / `networkHiddenFrom`, `LabelSpecs.tmdbIdIsNull` / `tmdbIdIn`, model record `VisibleLabels` (`FieldStateService.states` takes it). Closest readings (plan.md Feature 12 → "As built"): no unique name index (like genres, not like tags), names 1 to 300 characters. The field registration and the `studios` / `networks` response lists moved from 21.3 into 21.2 (V9's rows need the fields at startup, and `FieldPlumbingTest` the responses). 21.3: `EntryRequest` / `EntryInput.studios` / `networks` (names), `LabelService` links them by the genres' name rules through a small `CompanyKind` record of lambdas (one generic `setCompanies` for both kinds; lambdas keep the repository calls in `LabelService` for the ArchUnit rules), hiding like a genre (no merge), name length checked in `FieldStateService.validateLabels`; `StudioNetworkTest`, `HiddenModeLeakTest` (seed: a hidden studio and network on the visible movie, ones only hidden / trashed entries carry; networks sit on the visible movie in the seed so its counts stay), `FieldControllerTest`. `tmdbStudioIds` / `tmdbNetworkIds` come with 21.5 (they need `TmdbValues.studios` / `networks`). 21.4: the search needed no code (label fields go through `EntrySpecs.hasLabel` by `FieldMetadata.collection()`); tests `SearchServiceTest.studiosAndNetworksMatchLikeGenres`, `HiddenModeLeakTest.aSearchForAStudioOrNetworkNormalModeCannotSeeMatchesNothing`. 21.5: `TmdbCompany` (`production_companies`, `networks`), `TmdbValues.studios` / `networks` (`CompanyRef {tmdbId, name}`; networks null for a movie), `TmdbMapper.companies`, `TmdbService.forSession` leaves out hidden ones, diff fields `studio` / `network` (rule like the directors'), `TmdbCompanyDto {tmdbId, name}` in the preview and diff DTOs, `EntryRequest.tmdbStudioIds` / `tmdbNetworkIds` resolved in `LabelService` (`tmdbCompanies` / `companyFor`, the genres' backfill). `EntryApi.createFromPreview` ticks the first studio and network; `TmdbDiffTest.heatFromTmdb` names Warner Bros. Pictures. Tests `TmdbStudioNetworkTest`, `TmdbMapperTest`. Closest readings in plan.md ("As built": hidden ones not added on their own, the errors). 21.6: file version 6 (`ExportResponse.VERSION`, reads 1 to 6), `ExportCompany {name, tmdbId}` / `FullExportCompany` (+ `hidden`) / `ImportCompany` (raw `hidden`), `ImportedEntry.Company`, `LabelService.linkCompanies` (like `importedGenre`), name / id checks in `ImportService.validateLabels`; a file's `studios` / `networks` put their field key into `present`, so a movie's networks are "does not apply". Tests in `ExportImportTest` (seed, round trips, v5 file, linking, errors). 21.7: `seed.json` version 6, studios and networks added by a deterministic one-off script (session scratchpad, not kept; one entry per line as before): 15 studios (12 visible ones of visible live entries, some with fictional TMDB ids, some typed; hidden "Velvet Room Pictures" on visible and hidden entries; "Backroom Reels" only on hidden entries; "Dustbin Features" only on the trashed position 9), 6 networks (hidden "Midnight Channel" on visible and hidden series), entries with none, one and several. `DemoResetRepository.wipeLibrary` truncates the four new tables; `DemoSeedTest` (`STUDIOS`, `NETWORKS`, hidden-only counts, hidden names in no normal answer), `DemoSeedCoverageTest.studiosAndNetworks` and the "empty on some" check. `./mvnw test -Pdemo -Dtest='Demo*Test'` green. 21.8: models (`Entry.studios` / `networks`, `EntryRequest.studios` / `tmdbStudioIds` / `networks` / `tmdbNetworkIds`, `TmdbCompany`, `LabelKind` `studio` / `network`), `LabelService` URLs, `labelSuggestions` kinds, `field-values` (`isLabelKey`, `labelsOf`), `tmdb-values`, new `utils/company-ticks.ts` (like `filmmaker-ticks`, but only the first ticked: `firstOnly`, `alreadyCarried`, `sendCompanies`), the form's chips by key (`labelsFor` / `suggestionsFor` / `kindFor`), the Check step's row kind `label-list` (checkboxes while taken, chips when switched off or without candidates), the comparison rows, the Preview summary lines Studio / Network, the detail page's Studio / Network groups whose names link to `/` with `adv` `studio|network IN [name]` (`browseParams`), the query builder's suggestions. Closest reading: genres have no hide action in the UI (only the API and the eye-off icon, architecture.md "Normal and full build"), so studios and networks get the same: the icon through `app-item-badge` on their chips, no toggle. `npm test -- --watch=false` green (both builds, demo, build checks). 21.9: architecture.md (new section "Studio and network (step 21)", the label kinds in Hidden filtering / Specifications / Field metadata / API shape, link-only list, export v6, the field checklist's "Another label kind"), CLAUDE.md's link-only list; full runs `./mvnw test` (641 tests, 6 skipped), `./mvnw test -Pdemo` (682 tests, 10 skipped) and `npm test -- --watch=false` green (the frontend run after 21.8; 21.9 changed no frontend file).
- **Session 72 (step 21.1, coordinator):** Feature 12 designed from the user's answers (two fields `studio` ALL / `network` SERIES; lists with only TMDB's first pre-ticked; hideable like genres; detail-page names link to the library filter). Built as two more label kinds next to tags and genres.
- **Session 71 (step 20.12, coordinator):** step 20 archived (description, checklist, notes 66 to 70, future feature 4).

All notes (sessions 1 to 70) are in [progress-archive.md](archive/progress-archive.md).
