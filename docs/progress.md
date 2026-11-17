# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** Step 3, sub-task 3.7
- **Model choice changes:**
  - Step 3: opus instead of fable (user's choice, 2026-11-17; Fable needed usage credits)

## Checklist

### Step 1: Scaffold (sonnet, medium)
- [x] 1.1 git init, .gitignore, README
- [x] 1.2 docker-compose, named volume, .env.example
- [x] 1.3 Spring Boot backend, application.yml, Flyway placeholder
- [x] 1.4 hash-password command, password startup checks
- [x] 1.5 Angular shell, routing, proxy
- [x] 1.6 Testcontainers smoke test
- [x] Step 1 done criteria verified

### Step 2: Fields foundation (opus, high)
- [x] 2.1 V1__init.sql full schema + base field_definition rows
- [x] 2.2 JPA entities
- [x] 2.3 @EntryField, FieldType, FieldRegistry, startup check
- [x] 2.4 FieldStateService
- [x] 2.5 GET /api/fields
- [x] 2.6 Frontend field service + "value or unknown" input
- [x] 2.7 Tests
- [x] Step 2 done criteria verified

### Step 3: Auth, hidden mode, entry CRUD, trash (opus, high; planned: fable)
- [x] 3.1 Login, sessions, cookie, expiry, rate limit
- [x] 3.2 SessionContext, filters, shared repository layer
- [x] 3.3 Normal / full DTOs
- [x] 3.4 Entry CRUD + list filters
- [x] 3.5 Hidden tags and genres
- [x] 3.6 Trash
- [ ] 3.7 Frontend: login, list, detail, edit form, icon, trash
- [ ] 3.8 Tests (whole leak checklist)
- [ ] Step 3 done criteria verified

### Step 4: TMDB and add flow (opus, high)
- [ ] 4.1 TmdbClient + TmdbMapper
- [ ] 4.2 similar / search / preview endpoints
- [ ] 4.3 tmdb-diff + take over values
- [ ] 4.4 Frontend add stepper
- [ ] 4.5 Frontend comparison screen
- [ ] 4.6 Tests
- [ ] Step 4 done criteria verified

### Step 5: Watch tracking (sonnet, medium)
- [ ] 5.1 Watch events + lastWatched
- [ ] 5.2 Watchthroughs
- [ ] 5.3 Automatic status change
- [ ] 5.4 Frontend
- [ ] 5.5 Tests
- [ ] Step 5 done criteria verified

### Step 6: Dynamic search (fable, high)
- [ ] 6.1 FilterNode + validation
- [ ] 6.2 SpecificationBuilder
- [ ] 6.3 Search endpoint
- [ ] 6.4 Frontend query builder
- [ ] 6.5 Tests
- [ ] Step 6 done criteria verified

### Step 7: Tasks (opus, medium)
- [ ] 7.1 TaskService
- [ ] 7.2 Task endpoints
- [ ] 7.3 Frontend inbox + quick-fill
- [ ] 7.4 V2 rating demo migration
- [ ] 7.5 Tests
- [ ] Step 7 done criteria verified

### Step 8: Backup and export (sonnet, medium)
- [ ] 8.1 Backup / restore scripts
- [ ] 8.2 Export
- [ ] 8.3 Import
- [ ] 8.4 Frontend
- [ ] 8.5 Tests
- [ ] Step 8 done criteria verified

### Step 9: Polish (sonnet, medium)
- [ ] 9.1 Saved searches
- [ ] 9.2 Error format
- [ ] 9.3 Manual end-to-end check
- [ ] 9.4 Final ports and hosting (ask the user first)
- [ ] Step 9 done criteria verified

## Notes
Newest first. One entry per session or interruption: what was done, what is half-finished and where, decisions made that aren't in plan.md, and anything the next session must know.

### Session 2: Step 2 Fields foundation (opus)
- All of 2.1 to 2.7 done and committed; done criteria verified: backend 51 tests green (`./mvnw test`), frontend 29 green (`npm test -- --watch=false`). Startup check verified two ways: `FieldRegistryStartupTest` starts the real app with a test-only migration (`src/test/resources/db/broken-mapping`) and expects `FieldMappingException`; and by hand against the dev DB (extra `rating` row → app refuses to start; row removed → starts).
- Dev DB: the placeholder V1 was recorded in `flyway_schema_history`; that table (the only one, no data) was dropped in the dev DB so the real V1 applied on the next start. The volume was not touched.
- Decisions not in plan.md (closest readings, please review):
  1. Field keys are camelCase and identical in `field_definition`, the API and search (`releaseDate`, `runtimeMinutes`, `genre`, `tag`, ...).
  2. `field_definition` holds the *stored* fields: annotated columns plus `genre` and `tag`. Read-only computed fields (`lastWatched`, `seasonCount`, `totalEpisodes`, `watchthroughStatus`) have no row (they can never be unknown or missing); a row for one fails the startup check. The check compares keys both ways and `appliesTo`; `needs_input` is not in the annotation but read from the row.
  3. `hidden` is a registry field (BOOLEAN, `required`, `fullAccessOnly`) with a row (`needs_input=false`). In normal mode `FieldRegistry.find/fields(false)` behave as if it didn't exist, so writing it is rejected with exactly the same error as a nonexistent key, and `/api/fields` leaves it out. `FieldDto` has no full-access property at all.
  4. `title` and `type` are `required` (NOT NULL): no UNKNOWN/MISSING, no state operators. FieldStateService refuses to change `type` of an existing entry (would break movie/series-only columns).
  5. Tags/genres (MULTI): no UNKNOWN state; empty = MISSING, else KNOWN with sorted names; hidden labels are left out in normal mode. Writing them through FieldStateService throws UnsupportedOperationException: step 3.5 owns tag/genre writes (hidden-link rules).
  6. COMPUTED fields carry a `valueType` (DATE / NUMBER / ENUM) that decides operators (value-type comparisons + HAS_VALUE) and display. FieldStateService does not compute their values; steps 3/5 must.
  7. Write shape = read shape: `{state, value}`. KNOWN with a null/blank value clears (→ MISSING). `applyAll` validates everything first and changes nothing on any error (`FieldValidationException.errors()`: key → message).
  8. Operators per type are in `FieldType`; nullable columns add HAS_VALUE / IS_UNKNOWN / IS_MISSING, MULTI adds HAS_VALUE / IS_MISSING. Unknown display: "unknown" for text/enum/boolean/multi, "–" for number/date/duration. ENUM options come with humanized labels (`Want to watch`).
  9. Schema: every id is a UUID (also tag, genre, watch_event, watchthrough: no countable gaps); timestamps are TIMESTAMPTZ (Instant); extra CHECKs for enum values, `runtime_minutes > 0`, runtime movie-only, `series_status` series-only; `watchthrough.started_on` nullable; `auth_session.token_hash` is a hex VARCHAR(64) PK; `entry_unknown_field.field_key` FK has no cascade (a field-removal migration deletes the markers explicitly, as plan.md says).
  10. JPA: markers are `Entry.unknownFields` (`@ElementCollection` on `entry_unknown_field`, changed only via FieldStateService); tags/genres are `@ManyToMany`; `SeriesSeason` uses `@IdClass` plus a read-only `@ManyToOne entry`. **No EntryRepository yet on purpose**: step 3.2 builds the SessionContext repository layer.
  11. `GET /api/fields` always answers in normal mode for now (`FieldController.fields()` → `list(false)`); step 3.2 must pass `sessionContext.fullAccess()`. Spring Security is still the default; the controller test uses `@WithMockUser`.
  12. Field order = `Entry` declaration order, then genre, tag, then computed fields.
  13. Frontend: `fields/field.service.ts` (cached HttpClient + signals, `reload()` after login), `fields/field-format.ts` (format / parse / validate, same rules as the backend), `fields/value-or-unknown.component.ts` with `[(value)]` two-way binding via `model()` (not a ControlValueAccessor). ENUM/BOOLEAN use native selects; MULTI is a comma-separated text input until step 3.5 brings chips with autocomplete. `provideHttpClient(withFetch())` added. Test fixtures in `fields/test-fields.ts`.
  14. `TestcontainersConfiguration` is now public (used from `com.pmdb.fields` tests).

### Session 1: Step 1 Scaffold (sonnet)
- All of 1.1 to 1.6 done and committed; done criteria verified: `docker compose up -d` healthy, `spring-boot:run` starts (401 on /api/x from Security, as expected), `ng serve` compiles and serves; backend tests 7/7 green, frontend 2/2 green; `.env` and `backend/.env` are untracked (git check-ignore).
- Versions: Spring Boot 4.1.2 (Java 21, Maven wrapper), Hibernate 7.4, Angular 22.2 with Angular Material, Vitest as the Angular test runner. Package `com.pmdb`. Backend on 8080, `proxy.conf.json` forwards `/api` to it.
- Decisions not in plan.md: (1) `application.yml` uses empty defaults for the hash and TMDB placeholders (`${APP_PASSWORD_HASH_NORMAL:}`) so the startup check gives a clear message instead of an unresolved-placeholder error. (2) The check can only detect identical hash strings: two different hashes of the same password (different salts) cannot be told apart. (3) Test hashes live in `backend/src/test/resources/application.properties` (hashes of dummy passwords). (4) Testcontainers uses postgres:17 to match docker-compose. (5) Spring Security's default config is still active (everything returns 401); real auth comes in step 3.1. (6) Frontend pages are empty placeholders in `src/app/pages/`.
- Local dev: untracked `.env` (root) and `backend/.env` exist with a dev DB password and dev hashes; recreate from `.env.example` if missing.
- Windows notes: Java needs `JAVA_HOME` set in shells where it is not on PATH (see CLAUDE.md Commands).

