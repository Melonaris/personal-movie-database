# Finished build steps (archive)

Moved out of [build-steps.md](../build-steps.md) on 2026-11-21: the step descriptions of steps 1 to 10, 3R and 12, all done (steps 13 to 17 added on 2026-11-22). Their checklists and session notes are in [progress-archive.md](progress-archive.md). Read only when the history of a step matters.

## Step 1: Scaffold
**Model:** sonnet · **Effort:** medium · **Plan sections:** Stack & repo layout, Configuration & secrets

- 1.1 `git init`, `.gitignore` (Java, Node, IDE files, `.env`, `backend/.env`), `README.md` with how to run.
- 1.2 `docker-compose.yml`: postgres:17 with the named volume `pmdb-pgdata`, credentials from `.env`. `.env.example`.
- 1.3 Spring Boot backend (Maven, Java 21+): Web, Data JPA, Security, Validation, Flyway, Postgres driver. `application.yml` with placeholders only, `spring.config.import: optional:file:.env[.properties]`. Empty `V1__init.sql` placeholder so Flyway runs.
- 1.4 `hash-password` command, plus the startup checks for missing, invalid or identical password hashes.
- 1.5 Angular app (standalone, signals, Angular Material), routing shell with empty pages for list, detail, add, search, tasks, trash, login. `proxy.conf.json` forwarding `/api`.
- 1.6 Testcontainers set up in the backend, with one smoke test that starts the app against Postgres.

**Done when:** `docker compose up -d`, the backend and `ng serve` all start; the smoke test passes; `.env` is not tracked by git.

## Step 2: Fields foundation
**Model:** opus · **Effort:** high · **Plan sections:** Data model, Feature 1 (everything except "Tasks are computed")

- 2.1 `V1__init.sql`: the full schema from the data model (every table, index, `pg_trgm`, foreign keys, cascades), plus `field_definition` rows for all base fields.
- 2.2 JPA entities for every table.
- 2.3 `@EntryField` annotation, `FieldType` (all types with their operators and rules), `FieldRegistry` including computed fields, and the startup check against `field_definition`.
- 2.4 `FieldStateService`: KNOWN / UNKNOWN / MISSING, the consistency rules, and the API shape `{state, value}`.
- 2.5 `GET /api/fields`.
- 2.6 Frontend: the field-list service and the reusable "value or unknown" input component with the per-type unknown display.
- 2.7 Tests: field states, consistency rules, the startup check, and the component tests.

**Done when:** all tests pass; the startup check fails on a deliberately broken mapping.

## Step 3: Auth, hidden mode, entry CRUD, trash
**Model:** fable · **Effort:** high · **Plan sections:** Feature 3, Trash, Watch status (the status field only)

- 3.1 Login: checks both hashes, session table, opaque token in an HttpOnly cookie, 8-hour fixed expiry, logout, in-memory rate limiting, cleanup job for expired sessions.
- 3.2 `SessionContext`, `SessionAuthFilter`, Hibernate `visibleOnly` filter, `VisibilityFilterInterceptor`, and the shared repository layer that requires `SessionContext`.
- 3.3 Separate normal and full DTOs; `hidden` is only readable and writable in full mode.
- 3.4 Entry CRUD (create with every empty field confirmed, update through `FieldStateService`, get, list with Watchlist / Watched / Status needs input filters), 404 for hidden entries in normal mode.
- 3.5 Tags and genres with their own `hidden` flag: visibility rules, autocomplete, unique (`name`, `hidden`), normal-mode edits keep hidden links.
- 3.6 Trash: soft delete, trash list, restore, permanent delete, empty trash.
- 3.7 Frontend: login page, list and detail pages, edit form generated from `/api/fields`, full-mode icon, hide toggles only when the `hidden` property is present, trash page.
- 3.8 Tests: the whole hidden-mode leak checklist from plan.md, session expiry, trash.

**Done when:** every item of the leak checklist has a passing test.

## Step 3R: Refactor to a layered architecture
**Model:** opus · **Effort:** high · **Plan sections:** Feature 3 (hidden-mode rules and leak checklist), Feature 1 (field states), Key files

Added by the user after step 3. No new features: behavior stays the same in backend and frontend; only tests are adapted to the new API shape, packages and folders.

### Why
The step 3 backend groups code by feature and runs every entry through a generic, reflection-based field engine: raw `JsonNode` request bodies plus `EntryRequestReader`, `Map<String, FieldValue>` everywhere, `RegisteredField.set()` writing entity fields via `java.lang.reflect`, hand-written JPQL strings, and hidden filtering done twice (a custom `HibernateJpaDialect` subclass plus a static security-context lookup). The frontend mixes a by-type `pages/` folder with by-feature folders (`auth/`, `entries/`, `fields/`), keeps templates and styles inline in the `.ts` files, and puts test fixtures next to application code.

Target: a normal, readable Spring and Angular application: package by layer, typed DTOs, plain service classes, Spring Data repositories, one hidden-filter mechanism, dynamic queries via Specifications, and a by-type frontend layout.

### Backend: target package layout (`com.pmdb`)
- `controller/`: thin `@RestController`s. Only HTTP concerns: read and validate the request DTO, call one service method, map the result to a response DTO. No business logic, no repository access, no `JsonNode`.
  - `controller/dto/`: request and response records, grouped by resource (entry, auth, label, field, trash). DTOs are the API contract and live only here. Never JPA entities, never used outside the controller layer.
  - `controller/mapper/`: entity / model → response DTO, and request DTO → service input. MapStruct, or plain mapper classes if MapStruct is a problem. This is where the response type is chosen by mode: `FullEntryResponse` (with `hidden`) for full sessions, `EntryResponse` (without `hidden`) for normal sessions.
- `service/`: plain `@Service` classes, no interfaces (`EntryService`, `FieldStateService`, `LabelService`, `TrashService`, `AuthService`, `FieldMetadataService`, ...). All business rules live here: field states and unknown markers; hidden-link rules for tags and genres; "hidden only writable in full mode"; create requires every applicable field to be confirmed; trash rules. Services take and return model types (entities, enums, plain model records such as a service input or `EntryWithStates`). They never import anything from `controller/`.
- `model/`:
  - `model/entity/`: JPA entities
  - `model/enums/`: enums
  - `model/field/`: non-entity domain types: `FieldState`, `FieldType`, `Operator`, `AppliesTo`, `FieldMetadata` (key, label, type, appliesTo, needsInput, operators, min/max, enum values, unknown display), and the `@EntryField` annotation
- `repository/`: Spring Data JPA interfaces (`JpaRepository` + `JpaSpecificationExecutor`). No string-built JPQL; custom queries via `@Query` or Specifications.
  - `repository/spec/`: Specifications as reusable building blocks: `VisibilitySpecs.visibleTo(SessionContext)` (hidden filter for entries; same idea for tags and genres), `notDeleted()` / `inTrash()`, `EntrySpecs` for the list quick filters. Step 6 (dynamic search) builds its query tree out of these, so they must compose.
- Supporting packages (cross-cutting, not a layer):
  - `security/`: session cookie, `SessionAuthFilter`, `SessionContext` and its argument resolver, rate limiter, session cleanup job, password hash command and startup check
  - `config/`: Spring configuration only
  - `exception/`: exception types plus one `@RestControllerAdvice` with a single consistent error format

### Backend: layer rules
- Allowed dependencies: controller → service → repository. Every layer may use `model/`. Controllers never touch repositories. Services and repositories never import `controller/` (so never a DTO).
- `SessionContext` is passed explicitly from the controller to every service and repository call that returns entries, tags, genres or counts.
- The field registry (`FieldMetadataService`) only holds metadata, for `GET /api/fields`, the startup check, search and tasks. No reflection reads or writes of entity values anywhere.
- An ArchUnit test enforces these rules: no feature packages, controller → service → repository, nothing outside `controller/` uses `controller.dto`.

### Frontend: target layout (`frontend/src/app/`)
- `models/`: interfaces and types only, matching the backend request and response DTOs (entry, field, label, trash). No logic.
- `services/`: the only place that uses `HttpClient` (auth, entry, field, label, trash).
- `pages/<name>/`: one folder per route (login, list, detail, add, trash, search, tasks), each with `.ts`, `.html`, `.scss` and `.spec.ts`. Pages load data through services and compose components.
- `components/<name>/`: reusable components (entry-form, label-chips, value-or-unknown, hidden-icon). Inputs and outputs only; they never call services that hit the API.
- `guards/`, `interceptors/`, `utils/` (field-format)
- `testing/`: test fixtures only, never imported by application code.
- Separate `.html` and `.scss` files for every page and component, except trivially small ones.
- No feature folders (`auth/`, `entries/`, `fields/`) remain.

### Rules
- API shape:
  - Requests are typed DTOs, e.g. `EntryRequest { type, status, title, originalTitle, releaseDate, description, runtimeMinutes, seriesStatus, tags, genres, Set<String> unknownFields, Boolean hidden }`, validated with Bean Validation (`@NotBlank`, `@Min`, `@Max`, ...).
  - Responses: `EntryResponse` with typed fields plus a map `fieldStates {key: KNOWN|UNKNOWN|MISSING}`. `FullEntryResponse` additionally has `hidden`. Same pattern for tag/genre responses (`hidden` only in full mode).
  - PATCH semantics: only fields present in the request change. Pick a clean typed way to express "present" (e.g. `JsonNullable` or an explicit set of changed keys) and document the choice.
- Hidden mode keeps exactly the rules in plan.md → Feature 3 and the leak checklist:
  - `hidden` is ignored on writes unless the session is full (enforced in the service, not only by the DTO); normal mode never sees a `hidden` property, a 403 or an "already exists"
  - hidden entries answer 404 in normal mode
  - normal-mode edits keep hidden tag/genre links
  - the trash shows only visible entries in normal mode
  - in the frontend, the full-mode icon and hide toggles stay driven only by the presence of the `hidden` property
  - every repository access that returns entries, tags, genres or counts goes through `VisibilitySpecs.visibleTo(ctx)` or a repository method taking `SessionContext`. Remove `VisibilityJpaDialect` and `SessionContext.current()` / `currentIsRestricted()`.
- The leak-checklist tests from step 3.8 are the guarantee: they must all still exist and pass after the refactor. Adapt them to the new API shape, never weaken or delete one.
- Field states and unknown markers keep the semantics in plan.md (KNOWN / UNKNOWN / MISSING, consistency rules, create requires every applicable `needs_input` field confirmed).
- Do NOT change `V1__init.sql` or any other applied migration (applied to the user's dev DB; Flyway would fail on the checksum). The schema stays as is.

### Sub-tasks
- 3R.1 Write `docs/architecture.md`: backend (the four layers and supporting packages, the layer rules, where DTOs and mappers live and why, how hidden filtering works, how Specifications compose, how field states are computed and mapped); frontend (the by-type layout and its rules: who may use `HttpClient`, pages vs. components, `testing/`); the checklist for adding a new field (migration + `field_definition` row, entity, request/response DTO, mapper, metadata, frontend model). Commit before touching code.
- 3R.2 `model/`: entities, enums and field domain types moved and cleaned up.
- 3R.3 `repository/`: Spring Data repositories plus Specifications; remove `VisibilityJpaDialect`.
- 3R.4 `service/`: `FieldMetadataService` without reflection writes; `FieldStateService` against typed entities; entry, label, trash, auth services.
- 3R.5 `controller/`: `dto/`, `mapper/`, thin controllers; `exception/` with `@RestControllerAdvice`; security code moved into `security/`.
- 3R.6 ArchUnit test for the layer rules.
- 3R.7 Frontend: move to the by-type layout, split inline templates and styles into `.html`/`.scss` files, update models and services to the new API shape, fix all pages, components and tests.
- 3R.8 Full test run, backend and frontend, including every leak-checklist test. Manual smoke check: log in with both passwords; create, edit and hide an entry; check it's invisible in normal mode; trash and restore it.
- 3R.9 Docs: update plan.md (API shape, the parts of the architecture that changed, the frontend file names in "Key files"); CLAUDE.md: add a short "Architecture rules" section pointing to `docs/architecture.md`, stating that all later steps must follow it in backend and frontend; build-steps.md: update steps 4 to 9 wherever they name old classes, packages or frontend folders.

**Done when:**
- Backend and frontend tests are green, every leak-checklist test still exists, and the ArchUnit test passes.
- Backend: no class outside `repository/` builds JPQL strings; no reflection writes of entity fields remain; `VisibilityJpaDialect` is gone; no DTO is used outside `controller/`, and no entity is returned from a controller.
- Frontend: no `auth/`, `entries/` or `fields/` folders; `HttpClient` is used only in `services/`; components never call API services; pages and non-trivial components have separate `.html` and `.scss` files.
- `docs/architecture.md` exists and matches the code.
- Final report: what moved where (backend and frontend), the PATCH choice, and anything that deviates from plan.md.

## Step 4: TMDB and add flow
**Model:** opus · **Effort:** high · **Plan sections:** Feature 4

- 4.1 `service/TmdbClient` (RestClient, `en-US`, Caffeine cache) and `service/TmdbMapper` for movies and series, including seasons and airing status; TMDB response types are service-internal model records, the API responses are DTOs in `controller/dto/tmdb/`.
- 4.2 `GET /api/entries/similar` (pg_trgm via a native `@Query` in `EntryRepository` behind a `SessionContext` method, visible entries only), `GET /api/tmdb/search`, `GET /api/tmdb/preview` (saves nothing).
- 4.3 `GET /api/entries/{id}/tmdb-diff` and taking over selected values (a normal `PATCH /api/entries/{id}` with an `EntryRequest`), including season data.
- 4.4 Frontend add stepper in `pages/add/` (steps as components in `components/`, TMDB calls in `services/tmdb.service.ts`): title check → TMDB search → TMDB id check → preview with apply/overwrite/unknown per field and a live card → save. Manual entry path.
- 4.5 Frontend comparison screen for refresh.
- 4.6 Tests: WireMock with recorded TMDB responses (movie and series), the duplicate check including hidden entries, the preview saving nothing, the diff listing only differing fields.

**Done when:** a movie and a series can be added from TMDB end to end; tests pass.

## Step 5: Watch tracking
**Model:** sonnet · **Effort:** medium · **Plan sections:** watch_event, watchthrough, Watch status

- 5.1 Watch events (movies only) and the computed `lastWatched` (already read by `ComputedValuesService`; writes in `service/WatchEventService`).
- 5.2 Watchthroughs: start, update progress checked against `series_season`, finish, abandon, only one IN_PROGRESS per entry.
- 5.3 Automatic status change to WATCHED (also removes the unknown marker).
- 5.4 Frontend (`components/`, `services/watch.service.ts`): watch log on movie detail, watchthrough panel with "S2E5 of 8 · 13/24 episodes", "Continue watching" view.
- 5.5 Tests from the plan's watch tracking section, including the hidden filter on "continue watching".

**Done when:** tests pass; status changes automatically.

## Step 6: Dynamic search
**Model:** fable · **Effort:** high · **Plan sections:** Feature 2

- 6.1 `FilterNode` (sealed, Jackson polymorphic; request DTO in `controller/dto/search/`, mapped to a model filter tree for the service), validation of fields and operators against `FieldMetadataService`, depth and node count.
- 6.2 `SpecificationBuilder` (in `repository/spec/`, composed from `EntrySpecs` and run through `EntryRepository.findLive(ctx, spec, pageable)`): every operator, including HAS_VALUE / IS_UNKNOWN / IS_MISSING, join fields with `EXISTS`, computed fields, sorting and paging; trash and hidden filters always applied; hidden tags and genres match nothing in normal mode.
- 6.3 `POST /api/entries/search`.
- 6.4 Frontend: recursive `components/query-group/` (`QueryGroupComponent`), `pages/search/`, operator and value widgets per field type, quick title search, results list.
- 6.5 Tests: every operator, nested AND/OR, rejected input, the hidden and trash cases, and component tests for the query builder.

**Done when:** all search tests pass, including the hidden-mode cases.

## Step 7: Tasks
**Model:** opus · **Effort:** medium · **Plan sections:** Feature 1 → "Tasks are computed, not stored"

- 7.1 `service/TaskService`: the missing-field query as a `SessionContext` repository method / Specification (`applies_to`, `needs_input`, `NOT EXISTS` on markers, trash and hidden excluded).
- 7.2 `GET /api/tasks` (grouped counts per field, list of entries) and `PATCH /api/entries/{id}/fields` (same `EntryRequest` and PATCH semantics as `PATCH /api/entries/{id}`, can delegate to it).
- 7.3 Frontend (`pages/tasks/`, `services/task.service.ts`): task inbox, quick-fill mode, the "Refresh from TMDB" button opening the comparison screen.
- 7.4 Demo migration `V3__add_rating.sql` (`rating`, version 3; V2 is review finding R25's label migration), following the add-a-field checklist in architecture.md (entity, accessor, DTOs, frontend model), and the end-to-end check that tasks appear.
- 7.5 Tests from the plan's tasks section.

**Done when:** after the V3 migration, every existing entry shows a rating task; filling it in or marking it unknown removes it.

## Step 8: Backup and export
**Model:** sonnet · **Effort:** medium · **Plan sections:** Backup & export

- 8.1 `scripts/backup.sh` and `scripts/restore.sh` (pg_dump / pg_restore against the container, timestamped files).
- 8.2 `GET /api/export` (mode-dependent contents: separate normal / full export DTOs chosen in the mapper, like the entry responses).
- 8.3 `POST /api/import` with preview and confirm; `hidden` ignored in normal mode (read raw and only interpreted for full sessions, enforced in the service).
- 8.4 Frontend: export and import pages.
- 8.5 Tests: export → wipe → import round trip; the normal-mode export contains nothing hidden.

**Done when:** the round trip test passes, and a backup can be restored into a fresh volume.

## Step 9: Polish
**Model:** sonnet · **Effort:** medium

- 9.1 Saved searches (store the filter JSON).
- 9.2 Frontend error display for the API error format (`controller/ApiExceptionHandler`: 400 `{errors}`, bare 404 / 401 / 429; check new endpoints use it).
- 9.3 Run the full manual end-to-end check from plan.md → Verification and fix what it finds.
- 9.4 Final ports and hosting setup for backend and frontend, as the user decides at that point. Ask before choosing.

**Done when:** the manual end-to-end check passes.

## Step 10: Adult search switch for TMDB
**Model:** opus · **Effort:** high · **Plan sections:** Feature 3, Feature 4

- 10.1 TMDB search: `include_adult=false` in normal mode (as now), `include_adult=true` in full mode, taken from the `SessionContext`. The TMDB cache key includes the mode, so results never cross modes.
- 10.2 Preview, tmdb-diff and refresh: in normal mode, a TMDB title flagged `adult` answers exactly like a nonexistent TMDB id (same status and body).
- 10.3 Full mode only: the add preview pre-ticks "hidden" when TMDB flags the title `adult` or `softcore`; the user can untick it. Normal mode never sees this.
- 10.4 Update docs/plan.md (Feature 3 and 4) and docs/architecture.md if needed.
- 10.5 Tests:
  - normal-mode search never returns adult results and never sends `include_adult=true`; full-mode search does
  - a normal-mode preview or diff of an adult id equals the nonexistent-id response
  - cache separation between modes
  - the hidden pre-tick in full mode
  - the normal-mode cases added to the leak-checklist tests
- 10.6 Self-review of step 10's code.

**Done when:** all tests pass, including the leak checklist; in a full-mode session an adult title can be found and added with "hidden" pre-ticked, and in normal mode it can be neither found nor opened by id.

## Step 12: Frontend split into a normal and a full build
**Model:** opus · **Effort:** high · **Runs after:** 11.3b · **Plan sections:** Context item 3, Feature 3 (leak checklist, residual risks)

Goal: a normal session, or someone who isn't logged in, can't learn from anything the browser loads (JavaScript, CSS, HTML, source maps, file names) or from the API surface that a full mode or hiding exists. Hidden data is already protected; this protects the existence of the feature. One codebase, two builds: no copied frontend.

- 12.1 Design note first: a section "Normal and full build" in docs/architecture.md: how full-mode code is kept out of the normal build, how the backend serves the builds, caching, the dev workflow, and the rule for future features (full-mode UI only in the designated full-mode components or files). Commit before code.
- 12.2 Extract every full-mode piece into its own small components or files, each with an empty normal-build stand-in: hide toggles, the hidden icon and its tooltip, the "Only hidden" filter, the label hide action; the full-mode preview property for the pre-ticked hidden toggle (adult / softcore) and the code reading it; anything else found by searching for hidden, canHide, adult and softcore. Pages and shared components only use these through the designated files.
- 12.3 Two Angular build configurations (normal and full) using fileReplacements and/or compile-time constants (define), so the normal build contains no full-mode code, texts or property names. No source maps in either production build.
- 12.4 Build check: extend the R28 frontend architecture script, or add one next to it, run by npm test and by the Docker build. After a normal production build it searches the output for full-mode markers (e.g. hidden, Hidden, canHide, onlyHidden, adult, softcore, and the full build's file names) and fails on any hit. Prove it fails once by deliberately importing a full-mode component, then revert.
- 12.5 Backend serving (config/, security/, as architecture.md allows): the same URLs for everyone; unauthenticated and normal sessions get the normal build (it contains the login page); full sessions get the full build; a non-full request for any full-build file gets exactly the same bare 404 as an unknown path; index.html with `Cache-Control: no-store`, hashed assets may be cached; the frontend does a full page reload after login and logout so the right build loads. The Dockerfile builds both variants into the image. The SPA fallback never shadows `/api/**`.
- 12.6 API surface (R30 item 1): in normal mode, `PATCH /api/tags/{id}` and `/api/genres/{id}` answer exactly like an unknown path, and list endpoints don't accept or mention a hidden parameter. Check every other endpoint and parameter for full-only meaning and do the same.
- 12.7 Tests: backend: as a normal session and without a session, every full-build file and the full-only endpoints are byte-identical to an unknown path; full sessions get the full index.html; cache headers; `HiddenModeLeakTest` and `WRITE_ENDPOINT_TESTS` updated. Frontend: specs for both variants; the build check from 12.4.
- 12.8 Docs: finish R30 (reword plan.md Context item 3 to what is now guaranteed, remove or adjust the residual risk the split closes); update architecture.md, CLAUDE.md Commands (how to build and serve each variant, ng serve per configuration) and the add-a-field checklist if affected.
- 12.9 Manual check with a throwaway run (never the real DB): logged out and as a normal session, devtools → Sources and Network, search the loaded files for the markers: none found; log in as full: hide toggle, icon and filter work; log out and in as normal: the full build is gone after the reload.
- 12.10 Self-review of step 12's code.

**Done when:** all tests and both builds are green, the build check passes, and the manual check finds no full-mode trace in a normal session.

## Step 13: Actors (cast)
**Model:** opus · **Effort:** high · **Runs after:** the user approved the design and decided D1–D4 (2026-11-21, all four yes, D3 in the user's own design; recorded in plan.md → Feature 5 "Decisions D1–D4" and in progress.md) · **Plan sections:** Feature 5, Data model (`person`, `entry_cast`), Feature 3 (leak checklist, residual risks 1, 4, 6, 7), Feature 4 (credits, adult titles), Trash, Backup & export, Key files

Goal (the user's spec, 2026-11-21): when adding or refreshing a movie or series from TMDB, the user picks actors from its cast and attaches them to the entry, each with the character they play (several characters per actor, a voice flag); the entry page shows them with a picture given by URL or a clickable stand-in; actors are stored once, can be hidden like tags and genres, and are in the export. Nothing is ticked by default. The user approved D1–D4, so sub-tasks 13.10 to 13.13 are normal sub-tasks.

- 13.1 Design note first: a section "Cast (actors)" in docs/architecture.md: the classes per layer, the `VisibilitySpecs` additions (`personVisibleTo`, `personHiddenFrom`, `castVisibleTo`) and the deliberately non-filtering, link-only repository methods (`PersonRepository.findForLinking`; the role keys an entry already has, for the duplicate skip), the endpoints, the role-key rule (`credit_id`, `<credit_id>#<n>` for split characters), what the server resolves for `addCast`, the frontend pieces and the full-build slot `person-options` with its `.full` service (and the `check-architecture.mjs` rule change for `services/*.service.full.ts`). Update "Hidden filtering", "Specifications compose", "API shape" (`EntryRequest.addCast`), "Export and import", the frontend tree, "Normal and full build" (the new slot), and add a short note to the add-a-field checklist on entry data that is no field (seasons, cast). Record the user's D1–D4 decisions in plan.md Feature 5. Commit before code.
- 13.2 `V5__cast.sql` (`person`, `entry_cast`: columns, CHECKs, the unique `tmdb_person_id`, indexes, `ON DELETE CASCADE` from the entry, `RESTRICT` to the person; `tmdb_profile_path` for D3) and the entities `Person`, `CastRole`. Tests in the style of `SchemaTest` / `EntityMappingTest`: the CHECKs refuse a `javascript:` URL, a URL over 2000 characters, a negative order; deleting an entry deletes its roles and keeps the actor; a V4 database with data migrates.
- 13.3 Repositories and Specifications: `PersonRepository` (`find(ctx, id)`, `findForLinking(ctx, tmdbPersonId)`, `tmdbPersonIdsHiddenFrom(ctx, ids)`, the actors for the export), `CastRoleRepository` (`findForEntry(ctx, entryId)`, `findOwned(ctx, entryId, roleId)`, the role keys of an entry for the duplicate skip, `findAllVisible(ctx)` for the export, `remove(ctx, role)`), all built from `VisibilitySpecs`; both in `ArchitectureTest.GUARDED_REPOSITORIES` and only called through their `SessionContext` methods; no `boolean fullAccess` parameter. Tests: `VisibilitySpecsTest` for a hidden actor, an actor only on a hidden entry, only on a trashed entry, and on a hidden and a visible entry.
- 13.4 TMDB credits and recorded fixtures: `TmdbClient.movie` / `series` ask with `append_to_response=credits` / `aggregate_credits` (same caches, adult rule unchanged); the TMDB records in `model/tmdb/`; `TmdbMapper` → `TmdbValues.cast` (grouping a person's credits, billing order, the `" / "` split with role keys, the `(voice)` rule, dropping items without id or name; absent credits = an empty cast, so the static adult edge fixtures keep working; `profile_path` for D3, not for cast members TMDB flags `adult`). Fixtures recorded from the real TMDB per CLAUDE.md → Commands (`TMDB_LIVE_TEST=true TMDB_RECORD=true ./mvnw test -Dtest=TmdbFixtureRecorder`): the recorder's detail recordings get the append parameter, so the existing four (`movie-949`, `movie-120`, `tv-1396`, `tv-100088`) are re-recorded with their credits; new recordings: a live-action movie with an actor in two roles (look for both forms TMDB uses: two credits of one person, and one "A / B" text; candidates to check: Dr. Strangelove 935, Austin Powers 816, The Nutty Professor 9327) and animated titles with voice roles (an animated movie, e.g. Toy Story 862, and an animated series with episode counts and an actor in several roles, e.g. Arcane 94605 or BoJack Horseman 61222; prefer a small response). Check in each recorded file that the case is really there; if TMDB's data lacks one, derive an edge fixture from a recording in the recorder (like the existing derived ones) and say so. Mappings: the detail stubs also match `append_to_response`, so a test fails if the client stops asking. Fix exact-value tests if TMDB's data changed; `FixtureSecretsTest` green, and grep the repository for the token from `backend/.env` (without printing it) before committing. Tests: `TmdbMapperTest` (each case above, the first 20 by order), `TmdbClientTest` (the parameter; one request per title and mode).
- 13.5 Services: `CastService` (resolving `addCast` picks against TMDB's credits of the entry's title, validation keyed `addCast[i].tmdbRoleKey`, linking by TMDB person id hidden or not, the duplicate skip; list, edit, remove), `PersonService` (picture set and remove with the URL rule; `hidden` only for a full session); `TmdbService.preview` / `diff`: the cast for the session (hidden actors left out before the first 20 are taken) and `attachedRoleKeys`; `EntryService` create and update: `EntryInput.addCast` resolved before anything is written and applied after the entry is saved, in the same transaction. Tests: the service rules, all-or-nothing on errors, nothing attached that wasn't sent, a permanent delete removes the roles and keeps the actors, restore brings them back.
- 13.6 Controllers, DTOs, mappers: `EntryRequest.addCast` (Bean Validation, `EntryRequestValidationTest`), `EntryInput` (add-a-field checklist step 3: `ImportMapper.toImported`, the test helper `Inputs.java`), `cast` in `TmdbValuesResponse` **and** `FullTmdbPreviewResponse` (same order; `FieldPlumbingTest`), `TmdbDiffResponse.cast` and `attachedRoleKeys`; `CastController` (`GET /api/entries/{id}/cast`, `PATCH|DELETE /api/entries/{id}/cast/{roleId}`), `PersonController` (`PUT|DELETE /api/people/{id}/picture`), `FullAccessPersonController` (`@FullAccessOnly`, `PATCH /api/people/{id}`), `CastMapper` choosing `PersonResponse` / `FullPersonResponse` by mode (`hidden` read raw, `HiddenFlag.parse`). Tests: API tests (a `CastTest`) and `HiddenModeLeakTest`: the seed gets a hidden actor with a role on a visible entry, a visible-flagged actor only on a hidden entry and one only on a trashed entry (names with the secret marker); their ids join the ids the GET discovery calls with; `WRITE_ENDPOINT_TESTS` lists every new write endpoint with its test; `FULL_ONLY_ENDPOINTS` gets `PATCH /api/people/{id}`; the preview and diff cases (still 20 actors, none hidden); the `residualRisk4…` / `residualRisk7…` tests; a `SAMPLE_QUERY` for any new GET with required parameters.
- 13.7 Frontend, picking roles: `models/cast.model.ts`, `cast` / `attachedRoleKeys` in `models/tmdb.model.ts`, `addCast` in `EntryRequest`; `components/cast-picker/` (inputs: the TMDB cast and the attached keys; output: the picks; rows with attach checkbox, character input, Voice checkbox and episode count; nothing ticked), used in the add page's preview step and on the refresh page (the Cast section also when no field differs; the picks go into the same save); `utils/cast.ts` (rows ↔ picks). Specs for both variants.
- 13.8 Frontend, entry page and full mode: `services/cast.service.ts`, `services/person.service.ts`; `components/cast-list/` (roles with picture, name, character, voice mark, episodes; edit and remove), `components/person-picture/` (`referrerpolicy="no-referrer"`, a broken image falls back to the stand-in, the stand-in is a button that opens the URL input; change and remove), `utils/picture-url.ts` (the URL rule); the detail page wiring. Full build: the slot `components/person-options/` (`.full` + neutral stand-in, `fileReplacements`), `services/person-options.service.ts` (`.full` + no-op stand-in), the `check-architecture.mjs` rule allowing `HttpClient` in `services/*.service.full.ts`, the item badge on hidden actors. `npm test` (both spec variants, both production builds, the build check; a marker added for any new full-mode name or text without a marker word); show once that the checks fail when a shared file imports the new `.full` slot directly, then revert.
- 13.9 Export and import: file version 2 (`people`, the entries' `cast`), the normal and full shapes (`ExportPerson` / `FullExportPerson`), the import of versions 1 and 2 (actors by TMDB person id hidden or not, else created; `hidden` read raw and only for full sessions; existing actors never changed; validation keyed by position). Tests: `ExportImportTest` round trip with actors and roles (picture, hidden flag, voice, order, episode count, role key), a version 1 file still imports, the normal-mode export has no hidden actor and no actor only hidden or trashed entries use, the normal-mode import cases (residual risks 4 and 7).
- 13.10 Person page (D1): `GET /api/people/{id}/entries`, `pages/person/`, the link from the entry page, picture editing there; leak test (404 for the seeded hidden and only-hidden actors; only visible entries listed).
- 13.11 Actor search (D2): the search-only field `actor` (`FieldMetadata.searchOnly`, startup check, `/api/fields`; left out of forms, detail rows, field states, tasks, export and sorting), the `SpecificationBuilder` rule, `GET /api/people?q=&limit=`, the query condition's suggestions; tests incl. "a hidden actor matches nothing in normal mode" and the leak test's discovery of `/api/people`.
- 13.12 TMDB photo (D3, the user's design): `tmdbProfilePath` on the roles' `person` (stored when the actor is created from TMDB; never for cast members TMDB flags `adult`), and in the open picture input the greyscale preview of TMDB's photo with the three choices *Use TMDB photo*, *Keep empty* and your own URL (the image loads only once the input is open; `referrerpolicy="no-referrer"`). The column is part of 13.2, the mapping part of 13.4, storing it part of 13.5.
- 13.13 Adding an actor by hand (D4): `POST /api/entries/{id}/cast` (an existing actor by id, only one the session can see, or a new one by name), the form on the entry page with actor suggestions (needs 13.11's endpoint), `WRITE_ENDPOINT_TESTS`.
- 13.14 Docs: plan.md Feature 5 and the rest as built (decisions, closest readings), architecture.md, README (fixture list), CLAUDE.md Commands if they changed, future-features.md (feature 1 moved to plan.md Feature 5).
- 13.15 Manual check on a throwaway run (never the dev DB): `cd backend && ./mvnw spring-boot:test-run` (WireMock TMDB; once more with `TMDB_LIVE_TEST=true` for the real TMDB) with `npm run start:full`, then `npm start`. Add a movie with two roles of one actor ticked (one with Voice changed) and an animated series with voice roles; the entry page shows them; set a picture URL, a broken URL falls back to the stand-in, clicking the stand-in opens the input, remove the picture; the comparison screen shows the attached roles and attaches another; edit and remove a role; the D3 greyscale preview (use it, keep empty, own URL); add an actor by hand (D4, existing via the suggestions and a new name); the person page (D1); the actor search condition (D2). Full mode: hide an actor (badge, toggle). Normal mode: the actor is gone from the entry page, the preview and the comparison screen (still 20 actors), the suggestions, the search, the export, and its person page is a 404; devtools show no trace. Export, wipe (throwaway DB), import: actors and roles are back. A permanent delete keeps the actor.
- 13.16 Self-review of step 13's code.

**Done when:** I can tick actors and roles (with voice) on the preview and refresh screens, the entry page shows them with pictures or the clickable stand-in, a hidden actor never appears in normal mode, export/import keeps everything, all tests and the build check are green (backend incl. `ArchitectureTest` and every leak-checklist test; frontend specs of both variants, both production builds and the architecture check), and the manual check passes.

## Step 14: Review of the actors feature
**Model:** fable or opus, high (review); per wave (fixes) · **Runs after:** step 13

- 14.1 Read-only review of step 13's changes (backend and frontend) against CLAUDE.md, plan.md (Feature 5, the leak checklist and the residual risks) and architecture.md, focused on hidden mode (every path an actor, a role or a picture can take into a normal session: entry page, TMDB preview and comparison screen, export and import, the full-only endpoint, the build check), the TMDB "user chooses" rule, the picture URL rule and its rendering, and the open items step 13's self-review left under "Review notes" in progress.md. Findings go to `docs/review-<date>-actors.md`, numbered on from **R54**, grouped into waves (rules and docs → correctness and hidden mode → foundations bottom-up → upper layers → mechanical cleanup → large changes needing approval), each finding with a size and each wave with a model and an effort, the same way as step 11.
- 14.2 **Stop and ask the user** which findings and waves to apply.
- 14.3 Apply the approved waves, one subagent per wave, in order, with the wave's model and effort. Per finding: test first where behavior changes, fix, the affected tests, mark it done in the review file, commit as `review R<n>: <what>`. Per wave: full backend and frontend test suites (incl. ArchitectureTest, the frontend architecture check, both builds, the build check and every leak-checklist test). A fix bigger than its size or needing a design decision not in the review file is noted in the review file, skipped and reported.

**Done when:** every approved finding is done or explicitly skipped with a reason, and all tests are green.

## Step 15: Composer
**Model:** opus, high, built by the main session itself (the user's instruction of 2026-11-22: one session, no subagents) · **Source:** plan.md → Feature 6 (and the Data model, Feature 4, Backup & export lines naming it) · **Runs after:** step 14

- 15.1 Design in plan.md (Feature 6, Data model, Feature 4, Backup & export, leak checklist, residual risk 6), this step, the progress.md checklist; **the user approves before any code**.
- 15.2 Database and model: `V6__composer.sql` (table, unique `lower(name)`, unique `tmdb_person_id`, CHECKs, `entry.composer_id` with index, the `field_definition` row), entity `Composer`, `Entry.composer`, `ComposerRepository` (`search(ctx, q, limit)`, link-only `findForLinking` by TMDB person id and by name), `VisibilitySpecs.composerVisibleTo`. Tests: a migration test (CHECKs, unique name ignoring case, FK restrict), `VisibilitySpecsTest` (only-hidden, only-trashed, unused composers), `ArchitectureTest` green (link-only rule extended).
- 15.3 The REFERENCE field: `FieldType.REFERENCE`, `FieldKind.REFERENCE`, the hand-registered `composer` in `FieldMetadataService`, its state in `FieldStateService` (KNOWN / MISSING, no unknown), `EntryRequest.composer` with linking by name in a `ComposerService`, `composer` in `EntryResponse` / `FullEntryResponse`, `GET /api/composers`. Tests: `FieldControllerTest` (the `/api/fields` shape), entry create / update / clear / link ignoring case / unknown → 400, `FieldPlumbingTest`, `HiddenModeLeakTest` (seeded composer of only a hidden and of only a trashed entry; suggestions; residual-risk-6 test listed in `WRITE_ENDPOINT_TESTS`).
- 15.4 Search and sort: `SpecificationBuilder` EQ / NEQ / IN (name ignoring case), HAS_VALUE / IS_MISSING, sort by name (none last). Tests: `SearchControllerTest` / `SearchServiceTest`, the leak test (a hidden entry's composer finds nothing).
- 15.5 TMDB: composer candidates from the crew (`TmdbMapper`, `TmdbValues.composers`), preview and diff DTOs (normal and full shape), `differing`, `EntryRequest.tmdbComposerId` resolved and linked (TMDB person id, then name). Tests: `TmdbMapperTest` (Original Music Composer, the "Music" fallback of tv 61617, two composers of tv 100088 by episode count), `TmdbApiTest`, `TmdbDiffTest`, `TmdbAdultTest` shapes, errors (no TMDB id, not a candidate, unknown title).
- 15.6 Export and import, file version 3 (`composers`, `entry.composer`): normal / full shapes, linking on import, skipped entries. Tests: `ExportImportTest` round trip, v2 file still imports, normal export has no composer of only hidden entries, bad reference → 400.
- 15.7 Frontend: models, `services/composer.service.ts`, the `reference` widget with suggestions in the entry form, the detail rows, the query condition's value suggestions, the preview row (select of candidates → `tmdbComposerId`) and the comparison row. Specs for each; `npm test -- --watch=false` green (both builds, build check).
- 15.8 Docs and full runs: architecture.md (the REFERENCE kind, where the field checklist doesn't fit an FK, `composerVisibleTo`, export v3), CLAUDE.md's link-only list if a method was added there; full `./mvnw test` and `npm test -- --watch=false`.
- 15.9 Read-only self-review against CLAUDE.md and architecture.md (hidden mode first); findings in chat; **the user picks which to apply**; apply them, both suites green.
- 15.10 Archive (CLAUDE.md → "Archive"): this step and its checklist to the archive, future-features.md feature 2 to `archive/future-features-built.md`.

**Done when:** a composer can be taken from TMDB or set by hand, an entry points to one composer row, the search finds entries by composer, a composer of only hidden (or trashed) entries never shows in normal mode, export / import keeps composers, and all tests and the build check are green.

## Step 16: Trailer
**Model:** opus, high (one session, no subagents: the user's choice) · **Design:** plan.md → Feature 7 · **Runs after:** step 15

- 16.1 Design in plan.md (Feature 7, data model, TMDB, export), this step, the progress checklist; **stop for the user's OK**.
- 16.2 Backend field: V7 (`trailer_key` + `CHECK`, `field_definition` row `('trailer', 'ALL', false, 7)`), `FieldType.TRAILER`, `Entry.trailer`, the field checklist (accessor, `EntryInput` and its two positional calls, `EntryRequest` with `@Size(max = 2000)`, both responses), `service/TrailerLinks` (link or key → key, else 400 `trailer`). Tests: `TrailerLinksTest` (the shared accepted and rejected cases), create / PATCH / clear through the API with the link forms and a rejected link (`TrailerTest`), the `CHECK` rejects a bad key, `EntryRequestValidationTest`, `FieldPlumbingTest`, the startup checks, `/api/fields` shape.
- 16.3 TMDB: `append_to_response=…,videos` and `include_video_language=en,null` in `TmdbClient`, the recorder and every stub mapping; re-record the details (`TmdbFixtureRecorder`, live) and note in plan.md what TMDB sends; edge fixtures (zero, one, several videos, only teasers, only Vimeo, unofficial newer trailer, no language); `model/tmdb/TmdbVideos`, the pick in `TmdbMapper`, `TmdbValues.trailer` (+ `only`), `TmdbService.FIELDS`, `TmdbValuesResponse` / `FullTmdbPreviewResponse`. Tests: `TmdbMapperTest` per pick rule and edge fixture, the preview and the diff carry `trailer`, TMDB without a trailer is no difference, the full-mode preview DTO matches (`FieldPlumbingTest`), the live test asserts `videos` is present.
- 16.4 Security headers in `SecurityConfig` (CSP `frame-src https://www.youtube-nocookie.com; frame-ancestors 'none'; object-src 'none'; base-uri 'self'`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`). Test: `SecurityHeadersTest` on the frontend's `index.html`, an `/api` answer and a 401.
- 16.5 Export / import: `trailer` in `ExportEntry`, `FullExportEntry`, `ImportEntry`, `ImportMapper.toImported` (`present`), file version 4 (import reads 1 to 4), the import checks the trailer (400 `entries[n].trailer`). Tests: the round trip keeps it (`ExportImportTest.seed()`), a link in the file is stored as its key, a bad one is rejected, a version 3 file still imports.
- 16.6 Frontend basics: `utils/trailer-link.ts` (`trailerKey(raw)`, `watchUrl(key)`, `embedUrl(key)`) with the shared cases, models (`Entry.trailer`, `EntryRequest.trailer`, `TmdbValues.trailer`, `FieldWidget` `trailer`), `utils/tmdb-values.ts`, test fields and entries; `components/trailer-dialog` (Material dialog, iframe, close) and `services/trailer.service.ts`. Specs: the util's cases, the dialog renders the nocookie embed URL for a key and removes the iframe on close.
- 16.7 Frontend screens: the `trailer` widget in the entry form (link input, validation error, Preview button disabled while empty or invalid, sends the key, clear), the preview row and the comparison row with their Preview buttons, the detail page's Trailer button (only with a trailer; not in the field rows). Specs for each.
- 16.8 Docs as built (architecture.md: a "Trailer (step 16)" section, the checklist's step 7 note on a field TMDB picks from a list, the security headers), full `./mvnw test` and `npm test -- --watch=false`, a manual check on a throwaway run (`spring-boot:test-run` with the live TMDB, built app on its port, built-in browser): the preview's trailer plays in the overlay, the form previews a typed link before saving, the detail page plays it, closing stops it, the response headers are as designed.
- 16.9 Self-review (read-only, security headers and input validation first) against CLAUDE.md and architecture.md; findings in chat, the user picks, apply, both suites green.
- 16.10 Archive per CLAUDE.md: step 16 and its checklist, future-features.md feature 3 (future-features.md then only has its header).

**Done when:** the trailer comes from TMDB or is set by hand, a typed link can be previewed in the form before saving, the detail page plays it in an overlay without leaving the app, only the YouTube embed origin may be framed, export / import keep it, and all tests and the build check are green.

## Step 17: UI rework (one library page, slimmer navigation)
**Model:** sonnet, high · **Runs after:** step 16 · **Design:** plan.md → Feature 8 (decisions U1–U4)

Mainly frontend. The one backend change is 17.2. Each sub-task leaves a working app; specs are written with each sub-task, in both spec variants where a slot is involved.

- 17.1 Design in plan.md (Feature 8), this step, the checklist; **the user approves it** before any code.
- 17.2 Backend: the search's sort-only keys `createdAt`, `updatedAt`, `watchStarted` (`@Formula` on `Entry`: the start day of the IN_PROGRESS watchthrough; nulls last in both directions), accepted by `SearchService.checkSort`, not in `/api/fields`, not filterable (a condition on them is the usual 400). Tests: each order, ties fall back to title then id, an unknown key still 400, and a normal-mode test with hidden data seeded (a hidden series being watched is neither listed nor counted under `watchStarted`). `ArchitectureTest` green.
- 17.3 `utils/library-query.ts` (pure): the library state (title, quick filter, type, sort, page, size, advanced group, panel, add) ↔ URL query parameters, and state → `SearchRequest` (the advanced group first, then the fixed conditions; the request paths of the advanced conditions under `filter.children[0]`). Specs: URL round trip, defaults, unreadable parameters ignored, every combination maps to the right conditions.
- 17.4 The library page loads through the search endpoint from the URL state: title input (debounced, history replaced while typing), quick filters without "Status needs input", type, the sort select (presets + field sorts with direction, Recently started the default for Currently watching), paging. `list-options` (stand-in and full file) emits filter conditions instead of list parameters (same API otherwise). Specs: combined filters, the last request wins, URL round trip via the router, both variants for list-options.
- 17.5 Progress line (from `GET /api/continue-watching`, matched by entry id) and the "Needs input" badge (from `fieldStates` and `needsInput`). Specs incl. an entry without a running watchthrough and one with only non-task MISSING fields.
- 17.6 Advanced panel: the query builder and saved searches inline (reuse `app-query-group`, `app-saved-searches`), "Advanced · n" and Clear, condition errors under their rows, saved searches load / save / delete. Then delete `pages/search/` and its spec (its cases move to the library spec).
- 17.7 Add dialog: `+ Add` opens the add flow in a Material dialog (`pages/add/AddPage` becomes the dialog's content, no longer routed: it calls services, so it can't be a component; closest reading, noted in architecture.md), full screen at phone width; save / open existing / cancel as plan.md says; `add=1` in the URL. Specs: open, cancel keeps the library state, save navigates to the entry.
- 17.8 Remove the Continue watching page and its spec (route kept as a redirect in 17.10).
- 17.9 Top bar: Library · Tasks (badge, refreshed after navigation) · More (`mat-menu`: Trash, Export, Import with icons; hover and click / tap; keyboard; highlighted on its routes) · Logout. Specs: the menu by hover, click and keyboard (Enter, arrows, Escape returns focus), the badge (hidden at 0, the count from `/api/tasks`), the active highlight. Backend leak check: `HiddenModeLeakTest` already covers `GET /api/tasks`; add an assertion that `total` in normal mode excludes a hidden entry with open tasks if none exists.
- 17.10 Old routes `/search`, `/continue`, `/add` as redirects (query parameters kept), link fixes (Import "Open tasks" stays `/tasks`; any link to the removed pages; the Currently watching empty text). Specs for the redirects.
- 17.11 Phone layout (375 px): the search row wraps, quick filters scroll sideways, the bar and More menu fit, the dialog is full screen.
- 17.12 Docs as built (architecture.md frontend lists and "Normal and full build", plan.md "As built (step 17)" with closest readings, Key files), full suites (`./mvnw test`, `npm test -- --watch=false`: both variants, both builds, the build check), manual check on a throwaway run (`spring-boot:test-run` + `ng serve` and `start:full`), desktop and 375 px, normal and full build: every former page reachable, no feature lost.
- 17.13 Review: a full read-only review of the changed frontend and backend code against CLAUDE.md, plan.md and architecture.md, incl. accessibility of the menu and the search row; findings in `docs/review-<date>-ui-rework.md`, grouped into waves with model and effort like step 11. **Stop and ask the user** which to apply.
- 17.14 Apply the approved waves (one subagent per wave, commits `review R<n>: <what>`, both suites green after each wave).
- 17.15 Archive: step 17 → `archive/build-steps-done.md`, its checklist and the session notes → `archive/progress-archive.md`, the review file → `archive/`, the prompt → `archive/prompts/`.

**Done when:** the top bar shows only Library, Tasks (with badge), More and Logout; the library page does title search, advanced search with saved searches, quick filters (without "Status needs input"), type, sort and adding; the progress of currently watched series shows in the list; Trash, Export and Import are reachable through More with mouse, touch and keyboard; `/search`, `/continue` and `/add` lead to the right view; all tests and the build check are green; the manual check passes; and the review's approved findings are applied.
