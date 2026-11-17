# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** Step 2, verify done criteria
- **Model choice changes:** none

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
- [ ] Step 2 done criteria verified

### Step 3: Auth, hidden mode, entry CRUD, trash (fable, high)
- [ ] 3.1 Login, sessions, cookie, expiry, rate limit
- [ ] 3.2 SessionContext, filters, shared repository layer
- [ ] 3.3 Normal / full DTOs
- [ ] 3.4 Entry CRUD + list filters
- [ ] 3.5 Hidden tags and genres
- [ ] 3.6 Trash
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

### Session 1: Step 1 Scaffold (sonnet)
- All of 1.1 to 1.6 done and committed; done criteria verified: `docker compose up -d` healthy, `spring-boot:run` starts (401 on /api/x from Security, as expected), `ng serve` compiles and serves; backend tests 7/7 green, frontend 2/2 green; `.env` and `backend/.env` are untracked (git check-ignore).
- Versions: Spring Boot 4.1.2 (Java 21, Maven wrapper), Hibernate 7.4, Angular 22.2 with Angular Material, Vitest as the Angular test runner. Package `com.pmdb`. Backend on 8080, `proxy.conf.json` forwards `/api` to it.
- Decisions not in plan.md: (1) `application.yml` uses empty defaults for the hash and TMDB placeholders (`${APP_PASSWORD_HASH_NORMAL:}`) so the startup check gives a clear message instead of an unresolved-placeholder error. (2) The check can only detect identical hash strings: two different hashes of the same password (different salts) cannot be told apart. (3) Test hashes live in `backend/src/test/resources/application.properties` (hashes of dummy passwords). (4) Testcontainers uses postgres:17 to match docker-compose. (5) Spring Security's default config is still active (everything returns 401); real auth comes in step 3.1. (6) Frontend pages are empty placeholders in `src/app/pages/`.
- Local dev: untracked `.env` (root) and `backend/.env` exist with a dev DB password and dev hashes; recreate from `.env.example` if missing.
- Windows notes: Java needs `JAVA_HOME` set in shells where it is not on PATH (see CLAUDE.md Commands).

