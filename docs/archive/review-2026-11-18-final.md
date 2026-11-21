# Code review 2026-11-18 (final, step 11.1)

Read-only review of the backend, frontend, migrations, scripts and Docker setup at `6c5a362` (steps 1 to 10, 3R, 4.7 and review step R done), checked against `CLAUDE.md`, `docs/plan.md`, `docs/architecture.md`, the decisions in `docs/progress.md` and the first review `docs/review-2026-11-18.md`. Nothing the first review fixed has regressed; R9 stays won't-fix by user decision and is not re-reported. No application code was changed.

Test status: the suites were not re-run for this review (nothing changed since the last run). Last recorded at `6c5a362` (progress.md, Session 19): backend 358 tests, 0 failures, 4 skipped live tests; frontend 220; `ng build` clean. The findings below were confirmed by reading the code; none needed a build to confirm.

Every finding has a `Status:` line for the fixers. Update it to `done (<commit>)`, `won't fix (<reason>)` or `moved to R<n>`. Commit messages: `review R<n>: <what>`.

**Layers:** docs, model/schema, repository, service, controller, security, frontend, tests, ops (scripts/Docker).
**Sizes:** S = mechanical, < 30 min; M = local design change; L = cross-cutting.

---

## Wave 1: rules and docs

Make the rules and docs match the code and add the missing checks first, so the later waves are verified automatically.
**Suggested model:** sonnet, medium effort (all findings are S).

### R27: ArchitectureTest doesn't check the supporting-package rules, the "no static session lookup" rule, or new repositories
- **Files:** `backend/src/test/java/com/pmdb/ArchitectureTest.java` (rules 54-210, `GUARDED_REPOSITORIES` ~194, `theRulesCatchViolations` ~283); `CLAUDE.md` → "Architecture rules"; `docs/architecture.md` 40, 51.
- **What's wrong:** CLAUDE.md states rules that only hold today because nobody broke them:
  1. "`security/` depends only on `service/` and `model/`", "nothing depends on `config/`", "`exception/` depends on nothing". `NO_PACKAGE_CYCLES` only catches these when the dependency closes a cycle. Example: `exception` importing `model.field.FieldType`, or `security` importing a repository, creates no cycle and passes.
  2. "No static session lookup, no Hibernate filter". Nothing stops a service from calling `SecurityContextHolder.getContext()` (today only `security/SessionAuthFilter` and `SessionContextArgumentResolver` do), or an entity from getting `@org.hibernate.annotations.Filter` back.
  3. `GUARDED_REPOSITORIES` is a hand-kept list. A new repository for hidden-relevant data (the next "saved search") is unguarded until someone remembers to add it.
- **Fix:** add to `ArchitectureTest`, each with a violating class in the bad-class fixtures and an assertion in `theRulesCatchViolations`:
  - `noClasses().that().resideInAPackage("com.pmdb.security..").should().dependOnClassesThat().resideInAnyPackage("com.pmdb.controller..", "com.pmdb.repository..", "com.pmdb.config..")`
  - `noClasses().that().resideInAPackage("com.pmdb.exception..").should().dependOnClassesThat().resideInAnyPackage("com.pmdb.controller..", "com.pmdb.service..", "com.pmdb.repository..", "com.pmdb.model..", "com.pmdb.security..", "com.pmdb.config..")`
  - `noClasses().that().resideOutsideOfPackage("com.pmdb.config..").should().dependOnClassesThat().resideInAPackage("com.pmdb.config..")`
  - `noClasses().that().resideOutsideOfPackage("com.pmdb.security..").should().dependOnClassesThat().haveFullyQualifiedName("org.springframework.security.core.context.SecurityContextHolder")`
  - `noClasses().should().dependOnClassesThat().haveNameMatching("org\\.hibernate\\.annotations\\.(Filter|FilterDef|Filters|FilterDefs|FilterJoinTable)")`
  - every interface in `com.pmdb.repository` that is assignable to `org.springframework.data.repository.Repository` is either in `GUARDED_REPOSITORIES` or in a new explicit `UNGUARDED_REPOSITORIES = {AuthSessionRepository, FieldDefinitionRepository}` (with a comment why each holds no hidden-relevant data). A new repository then fails until someone decides.

  List the new rules in architecture.md's ArchUnit sentence (line 51).
- **Layer:** tests, docs · **Size:** S · **Depends on:** none
- Status: done (six new ArchitectureTest rules, each with a bad fixture asserted in theRulesCatchViolations; architecture.md updated)

### R28: The frontend layer rules are not checked by anything
- **Files:** `frontend/package.json` (`scripts`); `docs/architecture.md` → "Frontend" 168-176.
- **What's wrong:** the backend rules have `ArchitectureTest`; the frontend rules ("`HttpClient` only in `services/`", "components never call a service", "`testing/` never imported by application code", "every page and component has `.ts`, `.html`, `.scss` and `.spec.ts`", "models are types only") have no check. All hold today (checked by grep for this review), but a slip only shows in code review.
- **Fix:** add `frontend/scripts/check-architecture.mjs` (plain Node, no new dependency: `fs.readdirSync` recursive over `src/app`, regex on `import` lines) and run it as `"pretest": "node scripts/check-architecture.mjs"` so `npm test -- --watch=false` runs it first. Rules: an import of `@angular/common/http`'s `HttpClient` only in `services/*.service.ts` and `app.config.ts`; nothing under `components/`, `utils/` or `models/` imports from `services/`; no non-spec file imports from `testing/`; every directory under `pages/` and `components/` has the four files; `models/*.ts` import only from `models/`. Exit 1 with the offending file and rule. Check it fails once by adding a temporary `HttpClient` import to a component (then revert). Mention the script in architecture.md → "Frontend".
- **Layer:** tests, frontend · **Size:** S · **Depends on:** none
- Status: done (frontend/scripts/check-architecture.mjs as `pretest`; shown to fail on a temporary HttpClient / services / testing import in a component, a missing page file and a models import of services, then reverted)

### R29: Documentation inventory has drifted from the code
- **Files:** `docs/plan.md` 39-56 (Data model), 282 (Verification); `docs/architecture.md` 24-27, 77, 79, 101, 162-164.
- **What's wrong:**
  1. plan.md → Data model lists the `entry` columns without `rating` (V3) and has no `saved_search` table (V4). It is called "the source of truth" for the data model.
  2. plan.md → Verification "End-to-end by hand: `docker compose up -d`, start the backend and `ng serve`": since 9.4 `docker compose up -d` also starts the `app` container on 8080, so the backend started next clashes on the port (and the app runs migrations). Should be `docker compose up -d db`.
  3. architecture.md model root list (24-27) misses `ContinueWatching`, `WatchthroughInfo`, `Watchthroughs`.
  4. architecture.md "Specifications compose": `EntrySpecs` misses `hasTmdbId(id)`; `LabelSpecs` (79) lists only `nameContains`, `hasId`, `BY_NAME` but also has `tmdbGenreIdIsNull`, `nameEqualsIgnoreCase`, `tmdbGenreIdIn`.
  5. architecture.md frontend `utils/` (162-164) misses `import-file` and `watch-format`.
  6. architecture.md "Errors" (101): "a TMDB id TMDB doesn't know in search/preview": the search takes no id; it is the preview only.
- **Fix:** edit the six places. No code change.
- **Layer:** docs · **Size:** S · **Depends on:** none (R35 edits the restore wording, R38 the startup-check wording)
- Status: done (all six places edited: plan.md rating and saved_search, `up -d db`; architecture.md model list, specs, utils, Errors)

### R30: Two residual hidden-mode risks are not documented
- **Files:** `docs/plan.md` → Context item 3 ("Nothing visible on the client (tokens, responses, UI) may reveal that a second mode exists"), Feature 3 "Residual risks" 181-184; `frontend/src/app/components/entry-form`, `tmdb-preview`, `hidden-icon`, `pages/list` (hide toggle, "Hidden" tooltip, "Only hidden" filter); `controller/LabelController.java` 47-57 (`PATCH /api/tags/{id}`, `/api/genres/{id}`); `service/LabelService.java` 204-246 (`tmdbGenres`, `genreFor`), 271-283 (`importedGenre`).
- **What's wrong:**
  1. **The client code and the API surface reveal that a second mode exists.** The Angular bundle is public (served before login since 9.4, and to every session) and contains the hide toggle, the hidden icon with its "Hidden" tooltip, the "Only hidden" list filter and `canHide()`. The API has `PATCH /api/tags/{id}` / `/api/genres/{id}`, which in normal mode does nothing, and an ignored `?hidden=` list parameter. Anyone who opens devtools → Sources learns that something can be hidden, though never *what*. Plan.md's Context promises nothing on the client reveals the mode's existence; the leak checklist only covers rendered UI and responses.
  2. **Residual risk 1 is wider than written.** It covers the preview and the comparison screen omitting a hidden TMDB genre. The same fact can be learned by sending `tmdbGenreIds` directly on create / PATCH (the client knows TMDB's genre ids from TMDB): the hidden genre is linked (`findForLinking`) but not shown, so the entry comes back without the genre it asked for. An import file whose genre has the TMDB id of a hidden genre behaves the same (`importedGenre` → `genreFor`). Nothing new is revealed beyond item 1 of the list, but the list should say so.
- **Fix:** add both to "Residual risks" (items 4 and 5), and reword Context item 3 to what is actually guaranteed ("no token, response, header, count or rendered UI of a normal session reveals hidden data or whether the session is full"). **User decision for item 1:** accept it as a residual risk (recommended; the app runs on the user's own PC and the code is the same for everyone), or close the bundle part with R47 (wave 6, L).
- **Layer:** docs · **Size:** S · **Depends on:** none; R47 depends on the decision
- Status: done (item 2 in wave 1; item 1 closed by step 12, the build split and the full-only endpoints, with plan.md Context item 3 reworded and Feature 3 residual risk 5 added for what remains)

### R31: No test catches a column field forgotten in `ImportMapper`'s `present` set
- **Files:** `backend/src/main/java/com/pmdb/controller/mapper/ImportMapper.java` 69-87 (`addIfGiven` per field); `backend/src/test/java/com/pmdb/service/FieldPlumbingTest.java`; `docs/architecture.md` 189 (checklist item 8).
- **What's wrong:** `toImported` lists every column field by hand in `addIfGiven(present, "rating", e.rating())`. If a new field is added to `ImportEntry` and to the `EntryInput` constructor call but not to that list, the value is in the input but not in `present`, so `FieldStateService.prepare` never writes it: the import silently drops the field. The checklist says so, and only `ExportImportTest.seed()` would notice, if the author also remembered to seed the field. `FieldPlumbingTest.everyColumnFieldIsInTheExportAndImportDtos` checks the DTO components, not the mapper.
- **Fix:** add `FieldPlumbingTest.theImportMapperMarksEveryGivenColumnFieldPresent`: build an `ImportEntry` through its canonical constructor (`ImportEntry.class.getRecordComponents()` + `getDeclaredConstructor(types)`; tests may use reflection) with a non-null sample per component type (`EntryType.MOVIE`, any enum's first constant, `"x"`, `1`, `LocalDate.of(2000,1,1)`, `Instant.EPOCH`, empty lists, `null` for `hidden`), run `new ImportMapperImpl().toImported(SessionContext.NORMAL, entry)` and assert that `input().present()` contains every COLUMN key of the metadata except `hidden` (the mapper marks a key present whenever the file gives a value, whatever the entry type; the service checks the type later). Confirm it fails with the `rating` line removed (then revert). Name it in checklist item 8.
- **Layer:** tests · **Size:** S · **Depends on:** none
- Status: done (FieldPlumbingTest.theImportMapperMarksEveryGivenColumnFieldPresent; shown to fail with the rating line removed, then reverted; named in checklist item 8)

### R32: The "add a new field" checklist misses a few touch points
- **Files:** `docs/architecture.md` 178-190; `backend/src/main/java/com/pmdb/controller/mapper/ImportMapper.java` 83-85; `backend/src/test/java/com/pmdb/service/Inputs.java` 72; `frontend/src/app/models/entry.model.ts` 5-7.
- **What's wrong:** walking through a hypothetical ENUM field `source` (THEATER | STREAMING | DISC, all types, needs input) against the code:
  1. Migration with a CHECK, entity, accessor line, `EntryInput` component: covered (items 1-3). **Missing:** the two positional `new EntryInput(...)` calls outside the generated mapper, `ImportMapper.toImported` and the test helper `service/Inputs.java`. Both fail to compile, so nothing is lost, but the checklist claims "nothing else changes there".
  2. **Missing for ENUM fields:** the Java enum in `model/enums/`, the CHECK as `IN (...)` with the same constants (V1 has `entry_status_check`), and the TypeScript union type in `models/entry.model.ts` (like `EntryStatus`, `SeriesStatus`); the form gets its options from `/api/fields` (`enumValues`), so nothing else in the frontend.
  3. Request/response DTOs, frontend model, fixtures, TMDB path, export/import: covered (items 4-8); item 8 should name R31's test.
  4. **Missing:** "docs: the column in plan.md → Data model" (R29 shows it was forgotten for `rating`).
  5. **Missing (review note 7.4):** a MULTI (label) field that needs input would make labels part of a task; the quick-fill form then needs tag / genre suggestions (`labelSuggestions` wired into `pages/tasks`, like add / detail / search).
  6. Search, sort and the query builder need nothing for a column field: correct as written.
- **Fix:** add the items above to the checklist (keep its order: migration → entity → accessor + `EntryInput` incl. the two positional calls → DTOs → frontend model incl. enum union type → fixtures → TMDB → export / import → docs → tests).
- **Layer:** docs · **Size:** S · **Depends on:** R31 (item 8 names its test)
- Status: done (checklist: enum extras, the two positional EntryInput calls, TS union type, MULTI field suggestions, new docs item 9; tests renumbered to 10)

### R33: Nothing notices if TMDB stops sending `adult` / `softcore`, and the edge fixtures can't be re-derived
- **Files:** `backend/src/test/java/com/pmdb/service/TmdbLiveTest.java`; `backend/src/test/resources/wiremock/tmdb/__files/edge/movie-990100-adult.json`, `movie-990101-softcore.json`, `tv-990110-adult.json`, `search-movie-fake-adult-*.json`; `TmdbWireMockConfiguration.java`; review note 10.3.
- **What's wrong:** step 10 relies on `softcore` being in TMDB's v3 responses ("as recorded 2026-11-18"); `TmdbMapper.flagged` treats a missing flag as false. If TMDB drops or renames it, the full-mode pre-tick silently stops working and every test stays green, because the edge fixtures are static copies. The opt-in live test, the one place that sees real TMDB, doesn't check the flags. The derivation script lived in a session scratchpad only.
- **Fix:** in `TmdbLiveTest`, assert that a live `GET /movie/949`, `GET /tv/1396` and the first result of `search/movie?query=Heat` deserialize with `adult` and `softcore` (movie and tv) **non-null** (`Boolean.FALSE` for these titles); the failure message says the step 10 pre-tick depends on it. Write the manual derivation steps into `TmdbWireMockConfiguration`'s Javadoc next to the fixture list: copy the recorded file, change `id`, `title` / `name`, `original_*`, set the flags, drop `poster_path`, update the search mapping keyed on `include_adult`.
- **Layer:** tests · **Size:** S · **Depends on:** none
- Status: done (TmdbLiveTest.tmdbStillSendsTheAdultAndSoftcoreFlags, compiled but not run: opt-in, needs a token; search results only carry `adult`, so softcore is asserted on movie 949 and tv 1396 only; derivation steps in TmdbWireMockConfiguration's Javadoc)

---

## Wave 2: correctness and hidden mode

Bugs and leak risks. Small, targeted fixes, each with a failing test first.
**Suggested model:** opus, high effort.

### R34: Linking a label by name in normal mode reveals the spelling of a label only hidden entries use
- **Files:** `backend/src/main/java/com/pmdb/service/LabelService.java` 163-178 (`setTags`, `findNamed` at 171), 180-198 (`setGenres`, 190), 236-246 (`genreFor`), 259-283 (`link`, `importedGenre`); `repository/TagRepository.java` 39-44, `GenreRepository.java` 42-47 (`findNamed`), 55-57 (`findForLinking`).
- **What's wrong:** since R12, names link ignoring case, and an existing label keeps its spelling. In normal mode `findNamed(ctx, name, false)` finds **any** non-hidden label of that name, including one that no visible live entry carries (`tagVisibleTo` / `genreVisibleTo` would say "not visible"). Example with the leak test's seed: full mode created the hidden movie with the visible-flagged tag `zzsecret only-hidden-entry`. Normal mode creates an entry with the tag `ZZSECRET ONLY-HIDDEN-ENTRY` and gets back `zzsecret only-hidden-entry`. Without the hidden movie it would get its own spelling. So normal mode learns that a tag with that exact spelling exists although autocomplete never offered it. The same happens for genres by name, for import files (`link`, `importedGenre`), and for TMDB genre linking: a genre backfilled in full mode from a hand-typed `drama` on a hidden entry gets TMDB id 18, and normal mode's `tmdbGenreIds: [18]` then shows `drama` instead of TMDB's `Drama`. R10 closed the backfill variant; R12 opened this one. Before R12 the match was exact, so the spelling was always the client's own.
- **Fix:**
  - Tests first, each must fail today:
    - `HiddenModeLeakTest.linkingALabelOnlyHiddenEntriesUseKeepsTheTypedSpelling`: normal mode creates a movie with tag `SECRET.toUpperCase() + " ONLY-HIDDEN-ENTRY"`; `assertNoTrace` on the response, and the tag name equals the typed spelling.
    - The same for a genre in `LabelTest`, and for an import in `ExportImportTest.normalModeImportAndPreviewNeverRevealHiddenEntries`.
    - In `TmdbGenreLinkingTest`: a genre `drama` with `tmdb_genre_id = 18` carried only by a hidden entry; a normal-mode create of Heat with `tmdbGenreIds: [18]` shows TMDB's name `Drama`.
  - Implementation (recommended): one rule in `LabelService`. When a normal session links an existing, non-hidden label it can't see, the label takes the spelling normal mode would have created: the typed name, or TMDB's name for a TMDB genre. Then the answer is the same as if the label had not existed, because ids are random. Add `boolean visible(SessionContext, Label)` (via `tags.find(ctx, id)` / `genres.find(ctx, id)`), call it in `setTags`, `setGenres`, `link`, `importedGenre` and `genreFor` right after a label is resolved and before the entry is linked. If it returns false, call `setName(name)`. Hidden labels are never renamed; they are never shown in normal mode anyway. The tag index is on `lower(name)`, so renaming to a case variant can't conflict.
  - Side effect: full mode sees that label's new spelling. Document it in plan.md's leak checklist ("linking a name that only hidden or trashed entries use gives the typed spelling").
- **User decision:** the rename above (recommended), or accept it as residual risk 6 in plan.md and only add the test as documentation of the behaviour.
- User decision (2026-11-20): "Accept as residual risk" — i.e. keep today's behaviour; document it as residual risk 6 in plan.md (Feature 3 "Residual risks": in normal mode, linking a typed tag/genre name, an import or a TMDB genre to an existing label that only hidden or trashed entries use returns that label's existing spelling), and add a test that documents the behaviour (as the finding describes). No code change to the linking.
- **Layer:** service, repository · **Size:** M · **Depends on:** none
- Status: done (accepted as residual risk 6 in plan.md Feature 3, no code change; documenting tests `HiddenModeLeakTest.residualRisk6LinkingANameOnlyHiddenOrTrashedEntriesUseGivesItsExistingSpelling` (tag and genre by name, with a control), `ExportImportTest.residualRisk6AnImportedNameOnlyAHiddenEntryUsesGetsItsExistingSpelling`, `TmdbGenreLinkingTest.residualRisk6ATmdbGenreOnlyAHiddenEntryUsesKeepsItsSpelling`; they assert today's behaviour, the opposite of the must-fail tests above)

### R35: `restore.sh` can't restore a backup made before a migration, which is exactly the documented recovery path
- **Files:** `scripts/restore.sh` 6-9, 47-50; `README.md` 32, 77; `docs/progress.md` Session 18 warning; `V4__saved_search.sql`.
- **What's wrong:**
  1. `pg_restore --clean --if-exists` drops only the objects that are in the dump. The README says to back up before the first start migrates the real DB (V1 → V4). If that backup is restored after the migration, `saved_search` (V4) is not in the dump and survives, while `flyway_schema_history` goes back to V1. On the next start Flyway runs V2 and V3 again (fine on the restored V1 tables) and then V4's `CREATE TABLE saved_search` fails with "relation already exists". The app doesn't start, and the `app` container restart-loops. The same holds for any later migration that adds a table, index or type. Session 16 only tested a restore at the same schema version.
  2. The header and README say: to restore into a fresh volume, run `docker compose up -d` on an empty volume, then run the script. Since 9.4 that also starts `app`, which migrates the empty DB to V4 and stays connected during the restore. The same text says "stop the backend first". Nothing checks that.
- **Fix:**
  - Test first, on throwaway containers only (own names, own volume, never `pmdb-db` / `pmdb-pgdata`): apply V1 to V3, seed, back up, apply V4 and insert a saved search, restore. Expect: `saved_search` gone, Flyway history at V3, and applying V4 again succeeds. Also redo Session 16's same-version restore. Record the run in progress.md.
  - In `restore.sh`, replace `--clean --if-exists` with one all-or-nothing transaction inside the container: `{ echo 'DROP SCHEMA public CASCADE; CREATE SCHEMA public;'; pg_restore --no-owner -f - "$tmp"; } | psql -v ON_ERROR_STOP=1 --single-transaction -U "$POSTGRES_USER" -d "$POSTGRES_DB"`. `pg_trgm` lives in `public`; the dump recreates it, and the container's `POSTGRES_USER` is a superuser. A failure leaves the old data untouched.
  - Refuse to run while the app container is running: new option `--app-container NAME` (default `pmdb-app`, or `PMDB_APP_CONTAINER`). The message says `docker compose stop app`.
  - Docs (script header, README 77): for a fresh volume, run `docker compose up -d db`, then the restore, then `docker compose up -d app`.
- User decision (2026-11-20): "Yes, as described" — `restore.sh` drops and recreates the `public` schema in one transaction before restoring (so a backup made before a migration restores cleanly over a migrated database), and refuses to run while the `pmdb-app` container is running. Fix the docs that say to start the full stack during a restore.
- **Layer:** ops · **Size:** M · **Depends on:** none
- Status: done (`restore.sh` makes SQL with `pg_restore` first, then one `psql --single-transaction` with `ON_ERROR_STOP`: drop and recreate `public` like a fresh database's, then the dump; new `--app-container` / `PMDB_APP_CONTAINER`, default `pmdb-app`, refused while it runs; header, README, CLAUDE.md, plan.md; tested on throwaway `pmdb-backup-test-*` containers with real Flyway, the old script reproduced the V4 "already exists" failure first, see progress.md Session 25)

### R36: Quick fill with a field filter skips the next task after a partial answer
- **Files:** `frontend/src/app/pages/tasks/tasks.page.ts` 153-171 (`save`, line 168).
- **What's wrong:** after a save, quick fill stays on the same position if the task left the list, and moves to `position + 1` if it is still there. "Still there" is decided by `left.missingFields.length`. With a field filter (e.g. "Rating"), the list contains only entries missing that field. Answering the rating but not the description leaves `missingFields = ['description']`, so the page moves to `position + 1`, but the entry has left the filtered list. The next entry moved up into `position` and is never shown. Every partly answered task in a filtered quick fill skips one task.
- **Fix:**
  - Spec first in `tasks.page.spec.ts`: filter by `rating`; tasks A (`rating`, `description` missing) and B (`rating` missing). Answer only A's rating: the next task shown must be B, i.e. `page = 0`, not 1.
  - Implementation: `const field = this.field(); const stays = field ? left.missingFields.includes(field) : left.missingFields.length > 0; this.showTaskAt(stays ? position + 1 : position);`.
- **Layer:** frontend · **Size:** S · **Depends on:** none
- Status: done (quick fill stays on the position when the saved task no longer misses the filtered field; spec in `tasks.page.spec.ts`)

### R37: Watchthrough dates and some displayed dates use UTC, not the user's day (off by one in Docker)
- **Files:** `backend/src/main/java/com/pmdb/service/WatchthroughService.java` 96, 135 (`LocalDate.now()`); `frontend/src/app/components/watchthrough-panel/watchthrough-panel.component.ts` 53-59 (start sends no `startedOn`); `services/watch.service.ts` 50-56 (finish / abandon send `{}`); `components/watch-log/watch-log.component.ts` 29-31 (`today()`, local, correct); `pages/trash/trash.page.ts` 73 (`iso.slice(0, 10)`); `pages/export/export.page.ts` 35 (`toISOString().slice(0, 10)`); `docker-compose.yml` (`app` has no `TZ`).
- **What's wrong:** a viewing gets the browser's local date, but starting, finishing or abandoning a watchthrough takes the server's `LocalDate.now()`. In the `app` container the JVM runs in UTC, so in Central Europe everything done between local midnight and 01:00 / 02:00 is dated the previous day. The same action is dated differently depending on whether the backend runs in Docker or on the host. The trash's "deleted <date>" and the export file name also show the UTC date.
- **Fix:**
  - Specs first:
    - `watchthrough-panel.component.spec.ts`: start emits `startedOn` equal to the local date of a fixed `Date` (`vi.setSystemTime`).
    - `watch.service.spec.ts`: finish and abandon send `{finishedOn: <local date>}`.
    - trash spec: `deletedAt` `2026-01-01T23:30:00Z` shows the local calendar date of that instant.
  - Implementation:
    - Add `localDate(d = new Date())` and `localDay(iso)` to `utils/watch-format.ts` (or a new `utils/dates.ts`, then list it in architecture.md).
    - Use them in the watch log (replaces `today()`), the panel's start, `WatchService.finish` / `abandon`, the trash and the export file name.
    - The backend default stays as the fallback for API clients that send no date. Optionally add `TZ: ${TZ:-UTC}` to the `app` service and `TZ=` to `.env.example`, so even that fallback can be the user's zone.
- **Layer:** frontend, ops · **Size:** S · **Depends on:** none
- Status: done (new `utils/dates.ts` `localDate` / `localDay` for the watch log, watchthrough start, finish / abandon, trash and export file name; `TZ: ${TZ:-UTC}` on `app` plus `TZ=` in `.env.example` and README, checked with `docker compose config` on a scratch copy and a throwaway Temurin container, no app started)

### R38: A password that matches both hashes logs in as full, and plan.md promises a startup check that can't exist
- **Files:** `backend/src/main/java/com/pmdb/service/AuthService.java` 66-80 (`login`: `full` wins when both match); `security/PasswordHashStartupCheck.java` 33-39 (only identical hash strings); `docs/plan.md` 37 ("both hashes are for the same password"), 272.
- **What's wrong:** BCrypt salts every hash, so two hashes of the same password are different strings. The startup check only catches a pasted duplicate. If the user hashes the same password twice, the app starts, and that password opens a **full** session every time: there is no normal mode at all, and nothing says so. Plan.md claims startup refuses exactly this case.
- **Fix:**
  - Test first in `AuthServiceUnitTest`: hashes of the same password with different salts → `login` creates a session with `full_access = false`, and a captured log line names both settings (never a hash or the password).
  - Implementation, recommended: in `AuthService.login`, if `normal && full`, log `error("APP_PASSWORD_HASH_NORMAL and APP_PASSWORD_HASH_FULL match the same password; logging in with normal access. Create two hashes of two different passwords.")` and store `fullAccess = false`. An ambiguous password never gets full access. Both checks still run, so the timing is unchanged.
  - Reword plan.md 37 and 272 to "identical hashes" plus this login rule.
- **User decision:** normal access plus the error log (recommended), refusing the login (401, which locks the user out until the config is fixed), or keeping today's behaviour and only fixing the docs.
- User decision (2026-11-20, the user's own design, implemented exactly so): "hash-password asks for both passwords (each entered twice to confirm), refuses if they are the same, and prints both hashes ready for backend/.env. At login, a password that matches both hashes is refused with exactly the same response as a wrong password (same 401, body, headers and timing), so the client learns nothing. The server logs an error, server log only, never the password or the hashes: "Login refused: the password matches both configured hashes (APP_PASSWORD_HASH_NORMAL and APP_PASSWORD_HASH_FULL). Create new hashes with hash-password using two different passwords." No custom error code. Fix plan.md's claim that the startup check catches this (it only catches identical hash strings) and document the new behavior."
- **Layer:** security, docs · **Size:** S · **Depends on:** none
- Status: done (`AuthService.login` refuses a password matching both hashes like a wrong one, after both checks as always, and logs the user's error line once; `hash-password` asks for both passwords twice, refuses the same one, prints the two `.env` lines, reads four lines when piped; tests `AmbiguousPasswordLoginTest`, `AuthServiceUnitTest`, `HashPasswordCommandTest` failed before; plan.md, architecture.md, README, CLAUDE.md)

### R48: The export order is not deterministic for entries with equal `createdAt` (flaky `ExportImportTest`)
- **Found by:** the coordinator while verifying wave 1 (2026-11-19), not by the review. Applied in 11.3a wave 2.
- **Files:** `backend/src/test/java/com/pmdb/controller/ExportImportTest.java` 398-405 (`entriesAtTheSkippedPositionsAreLeftOut`); the export's entry ordering (step 8: "entries oldest first", see the export service / repository method that sorts by `createdAt`).
- **What's wrong:** in a full `./mvnw test` run, `entriesAtTheSkippedPositionsAreLeftOut` failed once with `["Three", "One"]` instead of `["One", "Three"]`; it passed 3 times in a row when run alone. Entries imported in one request get the same (or indistinguishable) `createdAt`, and the export sorts only by `createdAt`, so the order of ties depends on the database. The export file's order is then not stable between two exports of the same data, and the round-trip tests can flake.
- **Fix:** test first: import several entries in one request (equal `createdAt`) and assert that two exports return the same order, matching the file order. Then add a deterministic tie-breaker to the export sort: for entries with equal `createdAt`, keep the import/insert order if there is a stable column for it; otherwise sort by `createdAt`, then `title` (ignoring case), then `id`, and make the import assign strictly increasing `createdAt` for entries without one in the file (e.g. base time plus the file position in microseconds), so file order survives a round trip. Pick the smallest change that makes the order deterministic and file-order-preserving, document it in architecture.md → "Export and import".
- **Layer:** service / repository, tests · **Size:** S · **Depends on:** none
- Status: done (import gives entries without `createdAt` the start plus their file position in µs; export sorts by `createdAt`, `title` ignoring case, `id`; two `ExportImportTest` tests, 40 entries in file order and equal `createdAt` by title, both failed before)

---

## Wave 3: foundations, bottom-up (model → repository/specs → services)

**Suggested model:** opus, high effort for R39 (M); R40 to R42 are S and can go to sonnet, medium, after R39 (R40 touches `EntryService` too).

### R39: Season rules live in three services, and the import builds throwaway entities to reuse them
- **Files:** `backend/src/main/java/com/pmdb/service/EntryService.java` 190-206 (`validateSeasons`, package-private static); `WatchthroughService.java` 163-192 (`checkProgress`, package-private static), 195-215 (`info`); `ImportService.java` 141, 183-202 (builds `new SeriesSeason(null, …)` rows only to call `checkProgress`); review note 8.4.
- **What's wrong:** the season rules ("seasons are for series, numbers unique", "S2E5 needs a season 2 with at least 5 episodes", "S2E5 of 8 · 13/24") are split over `EntryService` and `WatchthroughService` and widened to package-private for `ImportService`. The import creates detached `SeriesSeason` entities with a null entry id just to pass them in. A rule change has to be found in three places, and the entity is misused as a value.
- **Fix:** a package-private `service/SeasonRules` (final class, static methods on `List<SeasonInfo>`):
  - `validate(EntryType, List<SeasonInfo>, Map<String,String> errors)`, the body of `validateSeasons`
  - `checkProgress(List<SeasonInfo>, Integer season, Integer episode)`
  - `progress(List<SeasonInfo>, Integer season, Integer episode)`, which returns `{inSeason, watched, total}` for `info`

  `WatchthroughService` maps its rows to `SeasonInfo` once per call. `EntryService.validateSeasons` and `WatchthroughService.checkProgress` go private or away. `ImportService` passes `input.seasons()` directly. Add a small `SeasonRulesTest` (no Spring); `WatchthroughTest`, `ExportImportTest` and `EntryControllerTest` must stay green unchanged.
- **Layer:** service · **Size:** M · **Depends on:** none
- Status: done (`service/SeasonRules` with `validate`, `checkProgress`, `progress` on `List<SeasonInfo>`, plus `SeasonRulesTest`; `EntryService.validateSeasons` private (only the "present" check), `WatchthroughService.checkProgress` gone, the import no longer builds `SeriesSeason` rows; architecture.md → Watch tracking)

### R40: The "by title" and "oldest first" entry sorts are defined in three services
- **Files:** `backend/src/main/java/com/pmdb/service/EntryService.java` 122-131 (`sortOf`, private), 23-33 (imports out of order: `HashSet` after `Map`, `Sort.Order` before `Sort`); `TaskService.java` 43 (`ORDER`, the same as `sortOf(TITLE)`); `ExportService.java` (`OLDEST_FIRST`); review notes 7.3 and 8.1.
- **What's wrong:** the title sort (title ignoring case, then id) exists twice, and the tasks and the list agree only by copy. The architecture puts sorting next to the specs ("Sorting is a Spring Data `Sort`").
- **Fix:** add `repository/spec/EntrySorts` with `BY_TITLE`, `OLDEST_FIRST` and `of(EntrySort)` (the `sortOf` switch). `EntryService`, `TaskService` and `ExportService` use it. Fix `EntryService`'s import order in the same commit. No behavior change; `TaskServiceTest`, `EntryControllerTest` and `ExportImportTest` must stay green. Mention `EntrySorts` in architecture.md → "Specifications compose".
- **Layer:** repository, service · **Size:** S · **Depends on:** R39 (both touch `EntryService`)
- Status: done (`repository/spec/EntrySorts` with `BY_TITLE`, `OLDEST_FIRST`, `of(EntrySort)`, used by `EntryService`, `TaskService`, `ExportService`; `EntryService` imports in order; architecture.md → Specifications compose. `TrashService`'s "deleted last first" sort stays where it is: not part of this finding)

### R41: "Continue watching" is sorted by creation time but documented as "most recently started"
- **Files:** `backend/src/main/java/com/pmdb/repository/WatchthroughRepository.java` 28, 73-81 (`findAllRunning` with `NEWEST_FIRST` = `createdAt desc`); `frontend/src/app/services/watch.service.ts` 62.
- **What's wrong:** a watchthrough's `startedOn` can be set to an earlier date, and an import creates every running watchthrough at import time in file order (oldest entry first). The list is then ordered by when the rows were written, not by when watching started, while both the Javadoc and the frontend say "most recently started first".
- **Fix:** test first in `WatchthroughTest`: series A started `2026-01-01` but created after series B started `2026-06-01`. Continue watching lists B first. Add `Sort RECENTLY_STARTED = Sort.by(Order.desc("startedOn").nullsLast(), Order.desc("createdAt"), Order.asc("id"))` and use it in `findAllRunning`. `findForEntry` keeps `NEWEST_FIRST`: within one series, creation order is the history.
- **Layer:** repository · **Size:** S · **Depends on:** none
- Status: done (`WatchthroughRepository.RECENTLY_STARTED` = `startedOn` desc nulls last, `createdAt` desc, `id`, used by `findAllRunning`; `findForEntry` keeps `NEWEST_FIRST`; new `WatchthroughTest.continueWatchingIsOrderedByTheStartDateNotByWhenTheWatchthroughWasCreated` failed before; the frontend comment was already right)

### R42: The label collection of a field is derived from its path by `substring` twice
- **Files:** `backend/src/main/java/com/pmdb/repository/spec/EntrySpecs.java` 145; `repository/spec/SpecificationBuilder.java` 121; `model/field/FieldMetadata.java`; review note 7.1.
- **What's wrong:** both turn `"tags.name"` into `"tags"` with `path().substring(0, path().indexOf('.'))`. A change in the path convention has to be found twice.
- **Fix:** add `FieldMetadata.labelCollection()`. It returns the part before the dot for a JOIN field and throws `IllegalStateException` otherwise. Use it in both places, with a one-line case in `FieldMetadataServiceTest`.
- **Layer:** model, repository · **Size:** S · **Depends on:** none
- Status: done (`FieldMetadata.labelCollection()`, `IllegalStateException` for a non-JOIN field, used by `EntrySpecs.fieldIsMissing` and `SpecificationBuilder.label`; `FieldMetadataServiceTest.labelFieldsNameTheirCollection`)

---

## Wave 4: upper layers (controllers, DTOs, mappers, then frontend)

**Suggested model:** sonnet, medium effort (both findings are S).

### R43: A mistyped value in an import file (or a search condition) is reported without its position
- **Files:** `backend/src/main/java/com/pmdb/controller/ApiExceptionHandler.java` 77-94 (`unreadable`: the key is the first property of the Jackson path); `frontend/src/app/utils/api-error.ts` (`positionLabel` already words `entries[3].type` → "Entry 4 type" and `filter.children[1].cmp` → "Condition 2 operator").
- **What's wrong:** for `{"entries": [..., {"type": "BOOK", ...}]}` the 400 is `{"errors": {"entries": "must be one of MOVIE, SERIES"}}`, with no position. With a file of 2000 entries the user can't find the bad one, while every service-side import error is keyed `entries[3].title`. A bad `cmp` in a search is keyed `filter`, so `splitSearchErrors` can't put it under its row.
- **Fix:**
  - Tests first:
    - `ExportImportTest`: an import with `entries[1].type = "BOOK"` → 400 `{"errors": {"entries[1].type": "must be one of MOVIE, SERIES"}}`.
    - `SearchControllerTest`: `filter.children[0].cmp = "NOPE"` → key `filter.children[0].cmp`.
    - The existing `EntryControllerTest` cases (`releaseDate`, `tags[0]` → `tag`) must stay unchanged.
  - Implementation: build the full path from `je.getPath()` (a property name gets `.name`, an index gets `[i]`). If the first property is `entries`, `filter` or `sort`, use the full path as the key, without `labelled`. Otherwise keep today's `fieldKey(first property)` with `labelled`.
- **Layer:** controller · **Size:** S · **Depends on:** none
- Status: done (unreadable-JSON errors under entries/filter/sort are keyed by the full path; tests in ExportImportTest and SearchControllerTest)

### R44: The trash page shows at most 200 entries, and "Empty trash" names only those
- **Files:** `frontend/src/app/pages/trash/trash.page.ts` 31-38 (`list(0, 200)`), 50-55 (`emptyTrash`: `n = entries().length`); `trash.page.html`.
- **What's wrong:** with more than 200 entries in the trash, the rest are invisible, and the confirmation says "Delete all 200 entries…" while `DELETE /api/trash` deletes all of them. That is a permanent deletion with a wrong count.
- **Fix:** spec first: a page answer with 200 items and `total: 250` → the confirmation text contains 250, and the page says "Showing 200 of 250". Keep the page's `total` in a signal and use it in the confirmation. Either add a `mat-paginator` like the list page (preferred: same pattern), or show the "Showing n of total" line.
- **Layer:** frontend · **Size:** S · **Depends on:** none
- Status: done (mat-paginator on the trash page; confirmation uses the page's total; spec added)

---

## Wave 5: mechanical cleanup

Only code that waves 2 to 4 don't touch.
**Suggested model:** sonnet, medium effort.

### R45: Leftovers: an unused TMDB field, a duplicate enum, misplaced beans
- **Files:**
  - `backend/src/main/java/com/pmdb/model/tmdb/TmdbSearchPage.java` 13, 16-20: `totalResults` is never read (since step 4), and after `withoutAdult` it still carries TMDB's count (review note 10.1).
  - `service/TmdbService.java` ~115-128: a private `AppliesTo` enum (`BOTH`, `MOVIE`, `SERIES`) duplicates `model/field/AppliesTo` (`ALL`, `MOVIE`, `SERIES` with `appliesTo(EntryType)`).
  - `config/SecurityConfig.java` 28, 32, 60-63: the parameter is still `AuthService login` (R23 renamed the fields only), and the general `Clock` bean and `@EnableScheduling` sit in the security configuration.
- **Fix:**
  - Remove `totalResults` (Jackson ignores the unknown `total_results`).
  - Use `model.field.AppliesTo` in `TmdbService.FIELDS` (`ALL` for `BOTH`, `f.appliesTo().appliesTo(e.getType())`).
  - Rename the parameter to `auth`. Move `Clock` and `@EnableScheduling` to a new `config/AppConfig`; nothing imports `config/`, so nothing else changes.

  No behavior change.
- **Layer:** model, service, config · **Size:** S · **Depends on:** none
- Status: done (`totalResults` removed from `TmdbSearchPage`; `TmdbService.FIELDS` uses `model.field.AppliesTo` with `ALL`; `SecurityConfig` parameter renamed `auth`, `Clock` and `@EnableScheduling` moved to new `config/AppConfig`; none of the files was touched by waves 2-4)

### R46: The "add from a TMDB preview" test helper exists twice
- **Files:** `backend/src/test/java/com/pmdb/controller/TmdbAdultTest.java` 250-270 (`addFromFullPreview`, `ok()`); `TmdbApiTest.java` 230-250 (`addFromPreview`, `ok()`); `EntryApi.java`; review note 10.2.
- **What's wrong:** both build the same create request from a preview (genres → `tmdbGenreIds`, drop the computed counts, set a status, `rating` unknown), and both have their own `ok()`. A change to the add flow's request has to be made twice in the tests.
- **Fix:** add `EntryApi.createFromPreview(Cookie session, String type, int tmdbId, Map<String, Object> overrides)` and `EntryApi.ok(MockHttpServletResponse)`. Use them in both classes. The tests stay unchanged in what they assert.
- **Layer:** tests · **Size:** S · **Depends on:** none
- Status: done (`EntryApi.createFromPreview(session, type, tmdbId, overrides)` and static `EntryApi.ok`; `TmdbAdultTest` and `TmdbApiTest` use them, their private copies are gone; assertions unchanged)

---

## Wave 6: large cross-cutting changes (each needs the user's explicit go)

**Suggested model:** opus or fable, high effort.

### R47: Keep the full-mode UI out of the code a normal session can load
- **Files:** `frontend/src/app/components/entry-form`, `tmdb-preview`, `hidden-icon`, `label-chips`, `query-condition`, `similar-entries`, `pages/list`, `pages/detail`, `pages/add`; `config/WebConfig.java`, `config/SecurityConfig.java`; `controller/LabelController.java` 47-57.
- **What:**
  - Move every full-mode piece (hide toggles, hidden icon, "Only hidden" filter, label hide action) into a lazily loaded chunk. Serve it only to full sessions: a static path under `/api/` behind the session filter, which answers a normal session with the bare 404 of an unknown path. The pages load it only when the data carries `hidden`.
  - Make `PATCH /api/tags|genres/{id}` answer a normal session exactly like an unknown path.
  - Add a build check that the main bundle contains no full-mode strings ("Hidden", `canHide`).
- **Cost:** 1 to 2 days. A second build output and a resource handler behind the session filter. Every page that renders a toggle gets a dynamic component slot. The specs for those pages change. A build-output check is needed. And the R30 leak-checklist wording changes.
- **Benefit:** closes R30 item 1 for someone who only has a normal session and devtools. It does not help against someone who knows this repository (the code is the same for everyone), and it never protected hidden *data*, only the fact that hiding exists.
- **Recommendation:** don't do it. Accept R30 item 1 as a residual risk.
- **Layer:** frontend, config, controller · **Size:** L · **Depends on:** R30 (the user's decision)
- Status: done in step 12 (build-time variant: a normal and a full build instead of a lazy chunk, served by session; the full-only endpoints in their own handler mapping; a build check)

---

## Review notes from progress.md → findings

| Note | Finding |
|---|---|
| Step 10, 1: `TmdbSearchPage.totalResults` unused | R45 |
| Step 10, 2: duplicated add-from-preview helper and `ok()` | R46 |
| Step 10, 3: static adult / softcore fixtures, no live check of the flags | R33 |
| Step 10, 4: `HiddenModeLeakTest.tmdbAdultTitlesDoNotExistInNormalMode` overlaps `TmdbAdultTest` | dismissed: deliberate. The leak test is the plan's checklist copy and must stay self-contained, so that every checklist item has one test in one class; `TmdbAdultTest` tests the behaviour in depth. Merging would hide a checklist item inside a behaviour test. |
| Step 9, 1: saved searches can't be renamed; a field removed later makes an old one fail | dismissed: a feature, not a defect. Since 9.2 a stale saved search fails with a readable 400 under its condition ("Condition 1 field is not a known field") and can be deleted; renaming is a new endpoint the user hasn't asked for. |
| Step 9, 2: `HiddenModeLeakTest` and `SavedSearchTest` overlap | dismissed: same reason as step 10, 4. |
| Step 9, 3: pages each keep a `string \| null` load error | dismissed: one signal plus one `failureMessage` call per page; a helper would save about two lines per page and add an indirection. |
| Step 8, 1: three "all live entries" sorts | R40 |
| Step 8, 2: one duplicate query per file entry in the import preview | dismissed: bounded by the 20000-entry limit of the request; a personal library of a few thousand entries is a few thousand indexed queries in one read-only transaction. Batching needs a new native trigram query; revisit only if a real preview is measured slow. |
| Step 8, 3: export and import read everything into memory | dismissed: same bound; an export of a few thousand entries is a few MB. |
| Step 8, 4: package-private season rules and throwaway `SeriesSeason` rows | R39 |
| Step 7, 1: label collection derived by `substring` twice | R42 |
| Step 7, 2: one count query per task field on every `GET /api/tasks` | dismissed: about 7 indexed counts per call on a personal database; a `counts=false` parameter would be an API change for no measured cost. |
| Step 7, 3: `TaskService` sort equals `EntryService.sortOf(TITLE)` | R40 |
| Step 7, 4: quick fill has no tag / genre suggestions | R32 (item 5: a checklist line for the day a label field needs input; today no label can be part of a task) |

---

## What's good and should stay

- **Hidden mode holds everywhere data is returned.** Every endpoint added in steps 7 to 10 follows the existing patterns:
  - tasks count and page through `countLive` / `findLive`
  - saved searches belong to their mode
  - the export maps labels explicitly from the filtered lists
  - the import reads `hidden` raw and only in full mode
  - adult TMDB titles answer byte for byte like unknown ids, and are never cached
  - the per-mode TMDB caches

  The SPA fallback never shadows `/api/**`, and an unknown API path is the same bare 404 or 401. `HiddenModeLeakTest`'s discovery of GET endpoints plus `WRITE_ENDPOINT_TESTS` keeps this from silently eroding.
- **One filtering mechanism, checked mechanically.** `VisibilitySpecs` is the only normal-mode predicate (R24). `NO_FULL_ACCESS_FLAG_IN_REPOSITORIES` and `REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT` make a bypass a test failure, and `theRulesCatchViolations` proves the rules bite.
- **Fields stay declarative.** The `rating` demo (V3) went in exactly along the checklist. `FieldPlumbingTest`, the two startup checks and `EntryRequestValidationTest` catch most omissions, and tasks needed no code for the new field.
- **Migrations are careful with real data.** V2 never merges a hidden and a visible label, never deletes a TMDB genre, and keeps the label the app already links by name. V3 adds the CHECK that matches the API. V4 deliberately has no unique name. Each has a migration test that seeds the previous version (`LabelNameMigrationTest`, `RatingMigrationTest`).
- **Ops is safe by default.** Ports are bound to 127.0.0.1, the container runs as non-root with no secrets in the image, `env_file` is raw for the `$` in BCrypt hashes, the backup and restore scripts never print credentials, and LF is forced for `*.sh`.
- **The error format is uniform and leak-free.** Normal-mode messages label only normal-mode fields, constraint names are logged but never returned, and unexpected errors are a bare 500 logged without query string or body.
- **The frontend follows its by-type layout without exception.** `HttpClient` only in services, components with inputs and outputs only, `testing/` never imported by app code, the last request wins on reloading pages, and full mode is recognised only from the data.
- **progress.md.** Every decision is recorded with its reason, and the self-review notes made this review's scope explicit.

---

## Open user decisions

1. **R30 item 1 / R47:** accept that the client code and API surface reveal that a hidden mode exists, documented as a residual risk (recommended), or build R47 (wave 6, L).
2. **R34:** when normal mode links a label name that only hidden or trashed entries use, the label takes the typed or TMDB spelling, a rename full mode will see (recommended). The alternative is to accept the spelling leak as a documented residual risk.
3. **R38:** a password that matches both hashes: normal access plus an error log (recommended), refuse the login, or keep today's full access and fix only the docs.
4. **R35:** confirm that `restore.sh` may drop and recreate the `public` schema in one transaction, and refuse to run while `pmdb-app` is running. It already replaces all data today, so this is a confirmation, not a new risk.
5. **Waves:** which waves and findings to apply (step 11.2). Wave 6 (R47) only with an explicit go.

---

## 11.3c: focused review of step 12

Read-only review of only step 12's changes (`git diff b0793c6 882d621`, the normal / full frontend split), against plan.md (Context item 3, Feature 3 leak checklist, residual risk 5), architecture.md ("Normal and full build", "Serving the frontend") and Session 26 in progress.md. Focus: whether a normal or unauthenticated client can learn that a full mode exists, the bundle check, serving and caching.

How it was checked besides reading: both production builds and the build check were run (`npm run check:build`: 37 normal and 39 full files, 22 only in the full build, passed), and a throwaway MockMvc probe (not committed) compared a full-only file and `PATCH /api/tags/{id}` with an unknown path, as a normal session and without one, for: CORS preflights (`Origin` + `Access-Control-Request-Method`, cross-site and same-site), `POST` / `OPTIONS` / `Range` / `Origin` on a file, a trailing slash, `//`, upper-case `/API`, a non-UUID id, URL-encoded paths (`/api/tag%73/…`, `/main%2DFULL0001.js`), `/frontend/full/main-…js`, `/../full/…` and `/./…`. Every pair was identical (status, all headers, body); the encoded and traversal paths are the firewall's bare 400 for both.

**Not findings** (checked, nothing to do):
- **Serving by construction holds.** A non-full request is resolved only in `frontend/normal/` (`FrontendBuildResolver`), and the method and `OPTIONS` checks of `ResourceHttpRequestHandler` run before the lookup, so every method, header and validator answers a full-only file exactly like an unknown one; missing files end as `NoResourceFoundException` → the bare 404 of `ApiExceptionHandler` (no error dispatch, no Boot error body, no `path` echo). No resolution cache, Boot's default mappings off, and `/frontend/full/…` or traversal can't reach the other build.
- **Caching.** A name both builds use has the same bytes (`check-build.mjs` fails otherwise), so a normal-cached `immutable` file a full session reuses is the file it would get anyway; a full session stores nothing (`no-store`); `index.html` is `no-store` for everyone, so the build is chosen on every page load. No ETag; `Last-Modified` and `Content-Length` only describe the file the session is served. Spring Security's own `no-cache` headers on 404s are the same for a full-only and an unknown path.
- **API surface.** `FullAccessHandlerMapping` returns no handler at all for a non-full request (no partial match, so no 405 / `Allow`); the normal mapping never sees `@FullAccessOnly` beans (ArchUnit). `HiddenModeLeakTest.everyFullOnlyEndpointAnswersOtherSessionsLikeAnUnknownPath` compares 7 methods × 4 bodies × 4 ids × (normal, no session) with `EntryApi.whole` (status, every header, body); the probe adds the preflight and path variants above.
- **Byte-identical claims in the tests** compare status, all headers and the body for no session and a normal session (`FrontendServingTest.aFullBuildFileAnswersANonFullRequestExactlyLikeAnUnknownPath`: GET, HEAD, GET with `If-Modified-Since`; the other methods are equal by construction, see above). `whole` compares the decoded body string, which for these empty bodies is the same as bytes.
- **Build check wiring.** `npm test` runs `pretest` (architecture check), both spec runs and `posttest` (`check:build`: both production builds, then `check-build.mjs`); every script exits 1 on a problem and npm stops. The Docker build runs `npm run check:build`, so a failing check fails the image build (but see R51 for the architecture check). Lazy routes (`loadComponent`) and dynamic `import()` of a `.full` file are refused by the architecture check's import scan; `angular.json` `assets` (`public/`), `styles` and `index.html` name no `.full` file today; there is no i18n.
- **The 401 reload can't loop:** `/api/auth/*` calls are excluded from the interceptor, and the guard's `/api/auth/session` check turns a 401 into "logged out" without a reload.
- **The marker list has no plain `hide`** although the full build uses it (`.hide-toggle`): Angular Material's tooltip, select and form-field code contains `hide` about 130 times, so it can't be a marker. The source-level rule in R51 covers the case it would catch (shared code reaching into a full file).
- **Out of scope, unchanged by step 12:** a direct `GET /error` gets Boot's generic error JSON (`status 999`). It names nothing hidden and is the same for every session.

### R49: `CurrentSession` is a static session lookup any layer may call
- **Files:** `backend/src/main/java/com/pmdb/security/CurrentSession.java` 16-33 (public static `get()` / `isFull()`); `backend/src/test/java/com/pmdb/ArchitectureTest.java` 230-235 (`NO_STATIC_SESSION_LOOKUP` only guards `SecurityContextHolder`), `BadService` ~443; `docs/architecture.md` 57 ("There is no static 'current session' lookup."), 58 (the ArchUnit list), 217.
- **What's wrong:** step 12 moved the security-context read into a public static helper. Session 26's reading (decision 3: the rule "no static session lookup" is about hidden filtering, so a lookup that only picks the build and the handler mapping is fine) is sound, and line 217 says so. But nothing enforces "only to choose the build and the handler mapping": a service or repository can call `CurrentSession.isFull()` instead of taking a `SessionContext`, and R27's ArchUnit rule doesn't notice, because it only looks for `SecurityContextHolder`, which is now behind the helper. Line 57 still says the lookup doesn't exist at all.
- **Why it matters:** the explicit `SessionContext` parameter is what makes hidden filtering reviewable and testable (one mechanism, `VisibilitySpecs`). A static `isFull()` in a service is exactly the shortcut the rule was meant to stop, and today it would pass every check.
- **Fix:** test first: in `ArchitectureTest`, a rule `CURRENT_SESSION_ONLY_IN_SECURITY_AND_CONFIG` (`noClasses().that().resideOutsideOfPackages("com.pmdb.security..", "com.pmdb.config..").should().dependOnClassesThat().belongToAnyOf(CurrentSession.class)`), checked against `MAIN`, plus a `CurrentSession.get()` call in the existing `BadService` fixture and an assertion in `theRulesCatchViolations` that the rule names it. Then architecture.md 57 ("…no static 'current session' lookup for data; the one reader, `security/CurrentSession`, only picks the frontend build and the handler mapping, and only `security/` and `config/` may use it") and the rule in line 58's list.
- **Layer:** tests, docs · **Size:** S · **Depends on:** none
- Status: done (`ArchitectureTest.CURRENT_SESSION_ONLY_IN_SECURITY_AND_CONFIG`, checked on `MAIN`; `BadService` calls `CurrentSession.isFull()` and `theRulesCatchViolations` asserts the rule names it, which R27's `NO_STATIC_SESSION_LOOKUP` didn't; architecture.md layer rules and ArchUnit list)

### R50: The build check's allowlist entry for the ripple enum masks any upper-case `HIDDEN`
- **Files:** `frontend/scripts/check-build.mjs` 33.
- **What's wrong:** the entry `/\b(?:[\w$]+\.)?HIDDEN\b(?:=\d+\]=`HIDDEN`)?/g` is meant for Material's `RippleState.HIDDEN`, but its prefix is optional, so it removes every upper-case word `HIDDEN` from the normal build before the markers are searched: a shared constant `Mode.HIDDEN`, a string `'HIDDEN'` or a text in capitals would pass the check. In today's normal build it matches exactly four places, all in the ripple (`e[e.HIDDEN=3]=`HIDDEN``, `state=xe.HIDDEN`, `t.state===xe.HIDDEN`, `t.state=xe.HIDDEN`).
- **Why it matters:** the allowlist is the only way a real marker can slip through the check; the script's own comment asks for short and specific entries.
- **Fix:** test first: put a tampered file with `` const m = `HIDDEN`; `` and `X.HIDDEN` into `dist/frontend/browser/` and show the check passes (wrong). Then narrow the entry to the enum's definition and its `state` comparisons: `/\b[\w$]+\[[\w$]+\.HIDDEN=\d+\]=`HIDDEN`|\bstate={1,3}[\w$]+\.HIDDEN\b/g`, and show the tampered output fails on both while the real build passes (no "allowlist entry no longer needed" warning).
- **Layer:** frontend (build check) · **Size:** S · **Depends on:** none
- Status: done (the entry matches only the enum's definition and `state=` / `state===` checks; a tampered `chunk-TAMPER01.js` with `` `HIDDEN` `` and `X.HIDDEN` passed before and fails on both now; the real build passes without an unused-entry warning)

### R51: The architecture check only sees `.full` files in import lines, and the Docker build doesn't run it
- **Files:** `frontend/scripts/check-architecture.mjs` 20-27 (`importsOf`), 66-69; `Dockerfile` 10; `docs/architecture.md` 184, 213, 215.
- **What's wrong:** the rule "nothing references a `.full` file directly" is checked on import specifiers only. A shared component with `templateUrl: './x.full.html'` or `styleUrl: './x.full.scss'`, a shared stylesheet with `@use './x.full'`, or an `angular.json` `styles` / `scripts` / `assets` entry naming a `.full` file pulls full-mode code into the normal build without failing the architecture check. The build check catches that only if the pulled-in text contains a marker word; full-mode names without one (the full build's `.hide-toggle` class, a text like "Make private") pass. And the Docker build runs only `npm run check:build`, so even the import rule isn't checked for the image.
- **Why it matters:** the marker search is a heuristic over minified output; the source rule is the precise one ("nothing outside the full configuration's `fileReplacements` reaches a full file"), and it should hold everywhere the image is built.
- **Fix:** test first: add a temporary `styleUrl: './entry-options.component.full.scss'` to a shared component and show `node scripts/check-architecture.mjs` passes (wrong). Then: (1) every non-`.full` `.ts`, `.html` and `.scss` file under `src/` (specs included) fails if its text names a `.full` file (a quoted path ending in `.full` or `.full.ts|html|scss|css`); (2) `angular.json` fails if any build or test option outside the `full` configuration's `fileReplacements` names a `.full` file; (3) the Dockerfile runs `node scripts/check-architecture.mjs` before `npm run check:build`. Show the temporary reference fails, revert it. architecture.md 184 / 213: the rule as now checked, and that the Docker build runs both checks.
- **Layer:** frontend (build checks), ops · **Size:** S · **Depends on:** none
- Status: done (`check-architecture.mjs`: any quoted reference to a `.full` file in a non-full `.ts` / `.html` / `.scss` / `.css` under `src/` fails, replacing the import-only rule, and so does an `angular.json` option outside the full `fileReplacements`; the Dockerfile runs the architecture check before `check:build`; architecture.md. Shown first: `styleUrls` with `entry-options.component.full.scss` in the stand-in passed both checks and put `.hide-toggle` into the normal build; afterwards it, a Sass `@use`, a direct import and an `angular.json` `styles` entry each fail; reverted. Frontend Docker stage built with both checks passing)

### R52: Only the tab where the session changed loads the app again
- **Files:** `frontend/src/app/services/auth.service.ts` 42-68 (`login`, `sessionEnded`), `services/page-load.service.ts`; `docs/architecture.md` 221 ("Reload"); progress.md Session 26, decision 4.
- **What's wrong:** after a login, a logout or a 401 the app is loaded again, but only in that tab. Other open tabs of the same browser share the session cookie and keep the build they were loaded with:
  - logout in tab B: a tab A with the full build keeps the full UI and the hidden entries it rendered until its next API call answers 401;
  - login in tab B with the other password (no logout first; the login deletes the old session, and tab A now sends the new cookie): tab A never gets a 401. A full-build tab A keeps the hide toggles and "Only hidden" (its cached `/api/fields` still lists `hidden`) while it talks as a normal session; a normal-build tab A now receives full responses, hidden entries without icon.
- **Why it matters:** decision 4 ("an expired full session doesn't keep the full build in memory") holds per tab only. The exposure needs a full user who leaves a full-mode tab open in a browser someone else then uses, and that person could read that tab anyway; so this is about the full UI and data outliving the session there, not about a remote normal session.
- **Fix:** test first (`auth.service.spec.ts`): a login and a `sessionEnded` post a message on a `BroadcastChannel` with a neutral name (e.g. `session`); a message from another tab loads the page again. Then `AuthService` opens the channel (skipped where `BroadcastChannel` is missing) and every tab that receives the message reloads (`PageLoadService`, at its current URL; the guard sends a logged-out tab to the login). Care is needed so that tabs that reload and get a 401 don't post again and reload each other in turn (post only from a user action, or only once per page load). The channel name and message must not name the full mode; the build check covers that.
- **Cost:** about an hour: a channel in `AuthService`, a reload method in `PageLoadService`, specs for posting, receiving and the no-loop rule; a manual check with two tabs on a throwaway run. Other tabs then reload when you log in or out in one, which is a visible behaviour change.
- **Benefit:** the full build and its rendered data disappear from every tab as soon as the session changes in one, which is what decision 4 meant. Small for a single-user app on localhost.
- **Recommendation:** optional; do it if the browser is ever shared, otherwise document it next to residual risk 5.
- **Layer:** frontend · **Size:** M · **Depends on:** none
- User decision (2026-11-21): apply
- Status: done (`AuthService` posts `changed` on the `BroadcastChannel` `session` (token `SESSION_CHANNEL`, null where the browser has none) after a login and when the session this page had confirmed ends (logout, 401); every other tab loads its page again (`PageLoadService.reload`: the current URL, the login page loads the library instead). No loops: a page that is already being replaced neither posts nor loads again, and a 401 posts only if this page had confirmed the session (a tab another tab loaded again never had). Specs first in `auth.service.spec.ts` (6 new, failing on "not posted" / "not reloaded" before the fix) and a new `page-load.service.spec.ts`; both production builds open the channel `session` and the build check passes. Manual check on an isolated Compose stack with two tabs: full logout in A → B reloaded into the normal login; normal login in A → B on the normal library; full login in A without logout → B on the full library; session deleted in the DB, then a 401 in A → both on the normal login; no further page loads in either tab afterwards)

### R53: A full-build tab whose session ended without a message stays put when a full-only page fails to load
- **Files:** `frontend/src/app/app.config.ts` (`provideRouter`), `services/auth.service.ts` (`changedElsewhere`, `leaving`), `services/page-load.service.ts`; `docs/architecture.md` ("Cross-tab reload"); progress.md Session 28, "Observation, not changed".
- **What's wrong:** found during R52's manual check. When a full session ends with no login / logout broadcast (it expired, or its row was deleted), a full-build tab still runs the full build. A route change to a page whose lazily loaded chunk exists only in the full build then fails silently: the request is no longer full, so the server answers it with the unknown path's 404 (by design), the dynamic `import()` rejects, the router ends the navigation with a `NavigationError` and the tab stays on its page, still showing the full UI and what it rendered, until some API call answers 401.
- **Why it matters:** decision 4 of Session 26 and R52 mean that the full build doesn't outlive its session in a tab; here it does until the next API call, and the user sees a link that does nothing.
- **Fix:** test first: with the app's router configuration, a failed lazy route load after the page has shown a route loads the page again (`PageLoadService.reload`) exactly once; a second failure in the same page doesn't load again, and a failure of a page's first navigation (a freshly loaded page) loads nothing, so there is no loop across page loads either. Then a `withNavigationErrorHandler` in `app.config.ts` that hands the error to `AuthService`, which reuses the reload path of a message from another tab (`leaving`, `PageLoadService.reload`). The server's 404 stays as it is; the code is in both builds and names nothing.
- **Layer:** frontend · **Size:** S · **Depends on:** R52
- User decision (2026-11-21): apply (found during R52's manual check, user approved the fix 2026-11-21)
- Status: done (`app.config.ts`: `withNavigationErrorHandler` hands a failed navigation to `AuthService.pageFailedToLoad`, which takes the reload path of a message from another tab (`leaving`, `PageLoadService.reload`), only once the router has shown a route (`Router.navigated`), so a freshly loaded page whose first navigation fails keeps the router's usual error. Any navigation error counts, not only a failed `import()`: browsers word that error differently, and the app's other navigation errors are none in practice. Spec first (`app.config.spec.ts` on the real `appConfig` with a rejecting `loadComponent`; 2 of 4 failed on "reload called 0 times" before the fix): one reload, none for further failures in the same page, none for a failed first navigation, none while the page is already being replaced. Server unchanged. Manual check on an isolated Compose stack (port 18080, own volume, test hashes): full login, session row deleted, click on Search → the tab loaded its page again (navigation type `reload`) into the normal build's login, same page-load time 6 s later)

### Step 12 review notes → findings

| Note | Finding |
|---|---|
| 1: three empty stand-in elements per place in the normal build's DOM | dismissed: neutral names that render nothing, accepted in plan.md residual risk 5; removing them would need directives that insert components without a host element in every page, a bigger change than the hint is worth. |
| 2: `EntryOptionsComponent.addTo(request)` is a public method the form calls through `viewChild` | dismissed: it only adds its part to the request it is handed (no service, no state outside), it is documented in architecture.md → "Normal and full build", and the output-only alternative needs an effect that emits, which Angular discourages. |
| 3: `WebConfig.FrontendFile` is ~80 lines of `Resource` delegation | dismissed: Spring has no per-resource header hook on the registration (`setCacheControl` is one value for all files); plain delegation, nothing to get wrong. |
| 4: the normal dev server with the full password shows `hidden` as a plain input | dismissed: development only (`ng serve`); in production the normal build only talks to a full session in the multi-tab case of R52. |
| 5: a full session caches nothing (`no-store`) | dismissed: on localhost the cost isn't measurable; `private` + `Vary: Cookie` would bring back exactly the cross-session caching question `no-store` avoids. |
