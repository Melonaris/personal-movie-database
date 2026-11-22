# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** step 15 (composer), sub-task 15.9 (self-review: the user picks the fixes). Still open: the user's backup of the real DB before the first start (runs V2–V6)
- **Model choice changes:**
  - Step 3: opus instead of fable (user's choice, 2026-11-17; Fable needed usage credits)
  - Step 6: opus instead of fable (user's choice, 2026-11-18)

## Checklist

Steps 1 to 14 (incl. 3R and R) are done; their checklists are in [progress-archive.md](archive/progress-archive.md).

### Step 15: Composer (opus, high, one session without subagents)
- [x] 15.1 Design in the docs, user approval (approved 2026-11-22: "Yes, build it")
- [x] 15.2 Database and model (V6, `Composer`, repository, `composerVisibleTo`)
- [x] 15.3 The REFERENCE field, entry request / response, `GET /api/composers`, leak test
- [x] 15.4 Search and sort
- [x] 15.5 TMDB composer candidates, preview, diff, `tmdbComposerId`
- [x] 15.6 Export and import (file version 3)
- [x] 15.7 Frontend (form, detail, search, preview, comparison)
- [x] 15.8 Docs and full test runs
- [ ] 15.9 Self-review, user picks fixes, applied
- [ ] 15.10 Archive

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

Older notes (sessions 1 to 31) are in [progress-archive.md](archive/progress-archive.md).

### Session 34: step 15, composer (opus, one session without subagents, the user's instruction)
The user approved the design on 2026-11-22 ("Yes, build it"); plan.md Feature 6 has it, with "As built (step 15)".
- **Backend:** V6 (`composer`, unique `lower(name)` and `tmdb_person_id`, `entry.composer_id` ON DELETE RESTRICT, `field_definition` row with `needs_input = false`), the REFERENCE field kind and type, `ComposerService` (resolve before writing, link by TMDB person id then name), `GET /api/composers` (`composerVisibleTo`), search and sort, TMDB candidates from the crew ("Original Music Composer", else Sound "Music"), `tmdbComposerId`, export file version 3.
- **Frontend:** `components/reference-input`, composer suggestions as a third `LabelService` kind, a `select` of TMDB composers on the preview and the comparison screen, the search's composer condition, `utils/import-file.ts` keeps `composers`.
- **Closest readings** (plan.md, architecture.md "Composer (step 15)" and the checklist note on reference fields): sub-tasks 15.2 and 15.3 were one commit (the startup check needs the field as soon as V6 runs); TMDB without a composer is never a difference; an existing composer keeps its spelling when TMDB's is linked to it by name; `EntryRequestValidationTest` excludes `tmdbComposerId` (no column field) and checks its bound on its own; the test helper `EntryApi.createFromPreview` takes the first TMDB composer like the preview's default (it made `composer` differ in older diff tests).
- Full backend `./mvnw test`: 497 tests, 1 failure (`EntryRequestValidationTest`, fixed and rerun green), 5 skipped live; the full run is repeated after the review fixes. Frontend `npm test -- --watch=false`: normal 345 passed + 25 skipped, full 360 passed + 10 skipped, both production builds, the architecture check and the build check green.
- Not done: no manual check in a running app (throwaway run); everything is covered by tests only.

### Session 33: step 14 follow-up, D4 duplicate pairs (opus)
The user's decision (2026-11-22), verbatim: "there should be logic outside the export import, that would show a modal or something that says actor character entry already exists. and then not add it". Recorded in plan.md Feature 5 → D4 "Duplicate pairs"; architecture.md "Cast (actors)" has the build.
- **Frontend:** `components/cast-add` gets the page's cast (`roles`) and, for a picked actor whose character the cast already has (`utils/character-names.ts`, a copy of `CharacterNames`), emits `duplicate` instead of `added` and keeps its values; the entry page shows the browser's dialog (`alert`, replaceable in specs like the existing `confirm`): "<Actor> as <Character> is already in this entry's cast. It is not added again." / "<Actor> without a character is already …" (the role the cast has names actor and character). A typed new name is never a duplicate.
- **Backend:** `CastService.add` with an existing actor's id returns the role the entry has (201, unchanged; the request's voice is ignored) and writes nothing.
- **Closest readings** (in plan.md D4): the dialog is `window.alert` (the app's dialog mechanism is the browser's `confirm`; "a modal or something"). The backend looks the pair up in the session-filtered `findForEntry`, not the link-only `rolePairsOf`: for a person-id pick both give the same roles (the entry is live and visible, the actor `personVisibleTo`, so all its roles on the entry are `castVisibleTo`), and the filtered read can never return a hidden actor's role; a hidden actor's same character neither blocks nor shows. The answer keeps the 201 shape with the existing role, so it is never an error or "already exists". The frontend copy follows Java exactly (`strip()`'s `Character.isWhitespace`, ASCII `\s` inside), shared cases `CharacterNamesTest.SHARED_CASES` ↔ `utils/character-names.spec.ts`, including an em space (stripped) and a no-break space (kept).
- New tests, failing before the fix: `CastTest.aPairTheEntryAlreadyHasIsNotAddedAgainByHand`, `HiddenModeLeakTest.addingAPairByHandTwiceNeverRevealsAHiddenActorsRole` (now listed for `POST /api/entries/{id}/cast` in `WRITE_ENDPOINT_TESTS`); `CharacterNamesTest.theCasesTheFrontendRepeats`; frontend `utils/character-names.spec.ts`, `cast-add` (duplicate not emitted, case / space variants, no character vs no character, another character / actor / a new name still added) and the detail page (dialog, no request; another actor sends).
- Full backend `./mvnw test`: 472 tests, 0 failures, 5 skipped live. Frontend `npm test -- --watch=false`: normal 328 passed + 25 skipped, full 343 passed + 10 skipped, both production builds, the architecture check and the build check green.

### Session 32: Step 14.3 waves 1, 2 and 5 (sonnet), waves 3 and 4 (opus)
Coordinator: every wave verified with its own full runs (backend and frontend one after the other) before the next started; last run after wave 5: backend 469 tests, 0 failures, 5 skipped live; frontend normal 306 + 25 skipped, full 321 + 10 skipped, both builds, the architecture check and the build check green. Step 14 done criteria ticked; the review file (Status lines now with the commit hashes), the step 13 / 14 descriptions, their checklists and the session notes 30 and 31 moved to `docs/archive/`. The open D4 question was decided by the user on 2026-11-22 (Session 33).

Wave 5 (sonnet, medium): R63 (c1b1ed1): `PersonService.get` removed (`CastServiceTest` reads the actor through `PersonRepository.find` in an `actor` helper), `PictureRequest` uses `PictureUrls.MESSAGE` / `MAX_LENGTH` (no ArchitectureTest rule hit; Step 13 note 5 marked fixed), `CastMapper` imports sorted, `ExportResponse` imports `Set`. Full backend `./mvnw test`: 469 tests, 0 failures, 5 skipped live. Frontend `npm test -- --watch=false`: normal 306 passed + 25 skipped, full 321 passed + 10 skipped, both production builds, the architecture check and the build check green.

Wave 4 (opus, high): R62 (ea58577), R55b (a457506 code, 8bf459e docs and status).
- **R62:** `ImportMapper.hiddenAt` collects every malformed `hidden` of the file (full mode only) into one 400 keyed by position (`people[1].hidden`, `entries[0].hidden`, `entries[0].tags[0].hidden`); the single-entry `toImported` takes the entry's index now (`FieldPlumbingTest` adjusted). New `ExportImportTest.aMalformedHiddenIsReportedWithItsPosition` failed before (bare `hidden` key).
- **R55b** (the user's "picture on request", plan.md Feature 5 and residual risk 7, architecture.md "Cast (actors)"): `components/suggestion-picture` in every row of `cast-add`'s and the actor condition's suggestions (the search page names `pictureFields = ['actor']`, passed down the query groups to the condition's `pictures`); `utils/suggestion-pictures.ts` (one open thumbnail, capture-phase keys); `person-picture` got `editable` (false = view only, the stand-in no button) and is the thumbnail, so the fallback is the existing one; `models/label.model.ts` `Suggestion` (a label or an actor with `pictureUrl`); a global rule in `styles.scss` lets Material's option text fill the row. No backend change: `GET /api/people` already carried `pictureUrl` (session-filtered). New specs (`suggestion-picture`, `cast-add`, `query-condition`, `query-group`, `person-picture`) failed before (compile: the component didn't exist).
- **Closest readings (in the review file, R55 status):** the thumbnail opens next to the icon inside the row; Escape closes the thumbnail first, the list with the next Escape; Tab reaches the icon only from a row highlighted with the arrow keys (otherwise Tab works as before, so tabbing through the form is unchanged); on the icon Enter / Space toggle, Escape closes the thumbnail (or returns to the input), Tab / Shift+Tab and the arrow keys return to the input; mouse clicks keep the focus in the input; typing or the list closing closes the thumbnail; the struck-through icon swallows its click (doesn't select the row either).
- Manual check on a throwaway run (`spring-boot:test-run` + `npm start`, built-in browser, normal mode): icons aligned at the right, thumbnail next to the icon, broken URL → stand-in, list stays open, nothing selected, Escape / Tab / Enter / Space as described, also in the search's "actor is"; everything stopped afterwards.
- Full backend `./mvnw test`: 469 tests, 0 failures, 5 skipped live. Frontend `npm test -- --watch=false`: normal 306 passed + 25 skipped, full 321 passed + 10 skipped, both production builds, the architecture check and the build check green.

Wave 3 (opus, high; interrupted once by the usage limit after the backend part, resumed without loss): R60 with the user's design (f3baee2 backend, 9dcee88 frontend, 43cea3f docs and status), R61 (cf06c60).
- **R60:** no TMDB role keys (`V5__cast.sql` edited in place, allowed: it has not run on the real DB; no unique index added). A TMDB role is its actor (TMDB person id) and character; `service/CharacterNames` compares ignoring case and extra spaces (one helper for the attached check, the duplicate skip and the import). Picks are `{tmdbPersonId, tmdbCharacter, character, voice}`; the diff's TMDB roles carry `attachedRoleIds` (only roles the session may see); the entry update takes `removeCast` (role ids). The frontend gets the attached state from the server and does not repeat the rule.
- **Closest readings (plan.md Feature 5 "As built (review R60)"):** `tmdbCharacter` in the pick so the server finds TMDB's role (episode count) even when the user edited the character; the duplicate skip compares the user's character against *every* role of the entry via the link-only `CastRoleRepository.rolePairsOf` (replaces `roleKeysOf`; the ArchUnit rule, architecture.md and the one CLAUDE.md mention updated, as allowed for this wave), silently, so a hidden actor's role is never revealed; `removeCast` is a field of the existing update (`PATCH /api/entries/{id}` and `/fields`), ignored on create, and an id the session can't use (a hidden actor's role, another entry's, unknown, already removed) is skipped silently, answered like an unknown id; `WRITE_ENDPOINT_TESTS` now allows several tests per endpoint and lists the new `theComparisonScreensSaveNeverTouchesOrRevealsAHiddenActorsRole` for both; a character TMDB repeats for one actor is one role (the first); no character equals only no character; D4 keeps "no duplicate check"; the import ignores an old v2 file's `tmdbRoleKey` (no version bump) and counts a repeated actor + character once (replaces the repeated-key rule; a D4 duplicate pair is merged by a round trip); either `addCast` or `removeCast` touches `updatedAt`.
- **R61:** an actor is created when a role of an imported entry names it or no entry of the file names it; actors only skipped entries name are left out (Review notes → Step 13 item 3 marked fixed).
- New tests that failed before their fix: `CastTest.aRoleOfTheSameActorAndCharacterIsAttachedAndUntickingRemovesIt` and `HiddenModeLeakTest.theComparisonScreensSaveNeverTouchesOrRevealsAHiddenActorsRole` (400 for the new pick shape), the frontend cast specs (compile errors on the new API), `ExportImportTest.anActorOnlySkippedEntriesUseIsNotCreated` (Actor B was created).
- Full backend `./mvnw test`: 468 tests, 0 failures, 5 skipped live. Frontend `npm test -- --watch=false`: normal 285 passed + 25 skipped, full 300 passed + 10 skipped, both production builds, the architecture check and the build check green.

Wave 2: R58 (`Person` is `@DynamicUpdate`; new non-transactional `PersonUpdateTest` with two real transactions, it failed before), R59 (frontend `checkedPictureUrl` refuses what `java.net.URI` refuses; the three-plus-two bad URLs and the `@`-in-path URL in both spec lists, the frontend spec failed before; `isPictureUrl` removed, `MAX_PICTURE_URL` un-exported; plan.md rule sentence). Full backend `./mvnw test`: 460 tests, 0 failures, 5 skipped live. Frontend: normal 284 passed + 25 skipped, full 299 passed + 10 skipped, both builds, architecture check and build check green.

Wave 1:
R54 (link-only methods named in CLAUDE.md and architecture.md, new ArchUnit rule `LINK_ONLY_METHODS_ONLY_WHERE_THEY_LINK` with a bad fixture; the coordinator's partial CLAUDE.md edit was committed with it, approved for this wave), R55 items 1, 2, 4, 5 (item 3 stays open as R55b in wave 4), R56 (`LoginTest.bothLoginsHaveSimilarTiming`: 30 alternating rounds, up to 3 attempts; plan.md sentence), R57 (three new tests, they pass without code changes). Full backend `./mvnw test`: 459 tests, 0 failures, 5 skipped live, green in all three runs (R56); runs 1 and 2 overlapped with a second, accidentally started loop of the same runs, only run 3 ran alone. Frontend: normal 284 passed + 25 skipped, full 299 passed + 10 skipped, both production builds, architecture check and build check green.
