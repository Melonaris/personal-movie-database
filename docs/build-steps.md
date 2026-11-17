# Build steps

This is the executable breakdown of the build order in [plan.md](plan.md). **plan.md is the source of truth for *what* to build.** This file says *in which order*, *with which model*, and *when a step is done*.

Every step runs as **one subagent** with the model and effort given here (see the workflow in [`CLAUDE.md`](../CLAUDE.md)). Every sub-task ends with a commit, so work can be resumed at any point. Progress is recorded in [progress.md](progress.md).

| Step | Name | Model | Effort |
|---|---|---|---|
| 1 | Scaffold | sonnet | medium |
| 2 | Fields foundation | opus | high |
| 3 | Auth, hidden mode, entry CRUD, trash | fable | high |
| 4 | TMDB and add flow | opus | high |
| 5 | Watch tracking | sonnet | medium |
| 6 | Dynamic search | fable | high |
| 7 | Tasks | opus | medium |
| 8 | Backup and export | sonnet | medium |
| 9 | Polish | sonnet | medium |

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

---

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

## Step 4: TMDB and add flow
**Model:** opus · **Effort:** high · **Plan sections:** Feature 4

- 4.1 `TmdbClient` (RestClient, `en-US`, Caffeine cache) and `TmdbMapper` for movies and series, including seasons and airing status.
- 4.2 `GET /api/entries/similar` (pg_trgm, visible entries only), `GET /api/tmdb/search`, `GET /api/tmdb/preview` (saves nothing).
- 4.3 `GET /api/entries/{id}/tmdb-diff` and taking over selected values, including season data.
- 4.4 Frontend add stepper: title check → TMDB search → TMDB id check → preview with apply/overwrite/unknown per field and a live card → save. Manual entry path.
- 4.5 Frontend comparison screen for refresh.
- 4.6 Tests: WireMock with recorded TMDB responses (movie and series), the duplicate check including hidden entries, the preview saving nothing, the diff listing only differing fields.

**Done when:** a movie and a series can be added from TMDB end to end; tests pass.

## Step 5: Watch tracking
**Model:** sonnet · **Effort:** medium · **Plan sections:** watch_event, watchthrough, Watch status

- 5.1 Watch events (movies only) and the computed `lastWatched`.
- 5.2 Watchthroughs: start, update progress checked against `series_season`, finish, abandon, only one IN_PROGRESS per entry.
- 5.3 Automatic status change to WATCHED (also removes the unknown marker).
- 5.4 Frontend: watch log on movie detail, watchthrough panel with "S2E5 of 8 · 13/24 episodes", "Continue watching" view.
- 5.5 Tests from the plan's watch tracking section, including the hidden filter on "continue watching".

**Done when:** tests pass; status changes automatically.

## Step 6: Dynamic search
**Model:** fable · **Effort:** high · **Plan sections:** Feature 2

- 6.1 `FilterNode` (sealed, Jackson polymorphic), validation of fields, operators, depth and node count.
- 6.2 `SpecificationBuilder`: every operator, including HAS_VALUE / IS_UNKNOWN / IS_MISSING, join fields with `EXISTS`, computed fields, sorting and paging; trash and hidden filters always applied; hidden tags and genres match nothing in normal mode.
- 6.3 `POST /api/entries/search`.
- 6.4 Frontend: recursive `QueryGroupComponent`, operator and value widgets per field type, quick title search, results list.
- 6.5 Tests: every operator, nested AND/OR, rejected input, the hidden and trash cases, and component tests for the query builder.

**Done when:** all search tests pass, including the hidden-mode cases.

## Step 7: Tasks
**Model:** opus · **Effort:** medium · **Plan sections:** Feature 1 → "Tasks are computed, not stored"

- 7.1 `TaskService`: the missing-field query (`applies_to`, `needs_input`, `NOT EXISTS` on markers, trash and hidden excluded).
- 7.2 `GET /api/tasks` (grouped counts per field, list of entries) and `PATCH /api/entries/{id}/fields`.
- 7.3 Frontend: task inbox, quick-fill mode, the "Refresh from TMDB" button opening the comparison screen.
- 7.4 Demo migration `V2__add_rating.sql` (`rating`, version 2), and the end-to-end check that tasks appear.
- 7.5 Tests from the plan's tasks section.

**Done when:** after the V2 migration, every existing entry shows a rating task; filling it in or marking it unknown removes it.

## Step 8: Backup and export
**Model:** sonnet · **Effort:** medium · **Plan sections:** Backup & export

- 8.1 `scripts/backup.sh` and `scripts/restore.sh` (pg_dump / pg_restore against the container, timestamped files).
- 8.2 `GET /api/export` (mode-dependent contents).
- 8.3 `POST /api/import` with preview and confirm; `hidden` ignored in normal mode.
- 8.4 Frontend: export and import pages.
- 8.5 Tests: export → wipe → import round trip; the normal-mode export contains nothing hidden.

**Done when:** the round trip test passes, and a backup can be restored into a fresh volume.

## Step 9: Polish
**Model:** sonnet · **Effort:** medium

- 9.1 Saved searches (store the filter JSON).
- 9.2 Consistent API error format and frontend error display.
- 9.3 Run the full manual end-to-end check from plan.md → Verification and fix what it finds.
- 9.4 Final ports and hosting setup for backend and frontend, as the user decides at that point. Ask before choosing.

**Done when:** the manual end-to-end check passes.
