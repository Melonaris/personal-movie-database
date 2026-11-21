# Personal Movie Database

A personal app for tracking watched and want-to-watch movies and series. Angular frontend, Spring Boot backend, Postgres in Docker.

## Read first
1. [docs/plan.md](docs/plan.md): **the source of truth for what to build**: data model, features, rules, tests.
2. [docs/build-steps.md](docs/build-steps.md): the steps in order, with sub-tasks, model, effort and done criteria.
3. [docs/progress.md](docs/progress.md): where the build currently stands, plus handoff notes.
4. [docs/architecture.md](docs/architecture.md): where code goes and the layer rules.

Ideas for later live in [docs/future-features.md](docs/future-features.md). They are not part of any step: don't build them unless the user asks.

## Archive: keep the working docs small
Every session pays for what it reads, so the files above hold only what is still needed. Finished material goes to [docs/archive/](docs/archive/) **as soon as it is no longer needed**, and nobody reads the archive unless a task really needs the history (e.g. why a decision was made).
- **Don't read** `docs/archive/` by default, and read only the sections of plan.md and architecture.md a task names.
- **Move to the archive** right away when it's done: a finished step's description in build-steps.md (`archive/build-steps-done.md`) and its checklist in progress.md; session notes in progress.md older than the current step (`archive/progress-archive.md`); a review file once all its waves are applied or skipped (`archive/review-*.md`); a built idea from future-features.md (`archive/future-features-built.md`); a used feature prompt (`archive/prompts/`).
- Leave a one-line pointer where the material was, fix links to it, and do the move in the commit that finishes the step or wave. plan.md and architecture.md describe the app as it is and are not archived; keep them current and drop text that no longer applies instead of appending.

## Architecture rules
Since step 3R the code follows [docs/architecture.md](docs/architecture.md). **All later steps must follow it, in the backend and the frontend.** In short:
- Backend packages by layer: `controller/` (thin, `dto/`, `mapper/`) → `service/` (all business rules) → `repository/` (Spring Data, `spec/`); `model/` for entities, enums, field types and plain records (incl. `SessionContext` and the `@ConfigurationProperties` records in `model/properties/`); `security/`, `config/`, `exception/` as supporting packages. No feature packages and no package cycles, supporting packages included: `security/` depends only on `service/` and `model/`, nothing depends on `config/`, and `exception/` depends on nothing (`ApiExceptionHandler` lives in `controller/`).
- DTOs only in `controller/`; services and repositories never import `controller/`; controllers never touch repositories or return entities.
- Hidden filtering has exactly one mechanism: `VisibilitySpecs` composed by repository methods that take a `SessionContext`, passed explicitly from the controller. Rows reached through their entry (watch data, seasons) use `VisibilitySpecs.ownerVisibleTo` / `entryVisibleTo`; aggregates are Criteria queries in repository fragments that use it too. No static session lookup, no Hibernate filter.
- No repository method takes a `boolean fullAccess` (ArchUnit-checked). The one documented exception is the native pg_trgm `EntryRepository.similarTitles`, only reachable through `findSimilarTitles(ctx, ...)`. Non-filtering by design: `GenreRepository.findForLinking` (link-only) and `remove(ctx, x)`. See architecture.md → "Hidden filtering".
- No reflection on entity values; no JPQL or `EntityManager` outside `repository/`.
- Frontend by type: `models/`, `services/` (the only `HttpClient` users), `pages/<name>/`, `components/<name>/` (inputs and outputs only), `guards/`, `interceptors/`, `utils/`, `testing/`. Separate `.html` / `.scss` per page and component.
- Normal and full build (step 12, architecture.md → "Normal and full build"): full-mode UI only in designated `*.full.*` files, each replacing a normal stand-in with the same API (`fileReplacements` of the `full` configuration); shared code never names the full mode. An endpoint only full mode can use goes into a `@FullAccessOnly` controller. The build check (`frontend/scripts/check-build.mjs`) must stay green.
- `ArchitectureTest` enforces the backend rules; a new field follows the checklist at the end of architecture.md.
- If a step needs something the rules don't cover, pick the closest reading, note it in progress.md and architecture.md, and mention it in the final report.

## How to build: one subagent per step
The main session is the **coordinator**. It doesn't write application code itself. For each step it starts **one subagent** with the Agent tool, using the `model` and `effort` listed for that step in build-steps.md (this file explicitly asks for those per-step settings). Subagents can't start further subagents, so each subagent does its whole step itself.

**Coordinator loop:**
1. Read progress.md and run `git status` and `git log --oneline -15`. Handle leftovers first (see "Resuming" below).
2. Find the next step with unchecked sub-tasks.
3. Start a subagent for that step with `model` and `effort` from the table. The brief contains:
   - the step number and name, and the instruction to read `CLAUDE.md`, `docs/plan.md` (the step's plan sections), `docs/build-steps.md` (the step) and `docs/progress.md`
   - which sub-task to start at, plus the latest progress notes
   - the working rules below, verbatim
4. When it returns, verify instead of trusting the report:
   - progress.md is updated
   - the commits exist
   - the tests run green (`./mvnw test` in `backend/`, `npm test -- --watch=false` in `frontend/`)
   - the step's done criteria hold

   If something is missing, start a new subagent with the same model to fix it.
5. Report the result to the user in a few lines. Go on to the next step only if the user asked for more than one step. Otherwise stop and say which step is next.

If the user picks a different model for a step (e.g. opus instead of fable), use it and record it in progress.md under "Model choice changes".

## Working rules (for every subagent)
- **One sub-task at a time, in order.** After each sub-task:
  - run the relevant tests
  - tick it in progress.md and update "Current position"
  - commit everything, including progress.md, with the message `step X.Y: <what>`
  - end the commit message with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`

  The user asked for these commits so work can be resumed at any point. Never push.
- **Small, working commits.** Never leave the build broken between sub-tasks. If a sub-task is large, commit intermediate working states as `step X.Y (part): <what>`.
- **About to run out of budget or stopping early:**
  - mark the current sub-task `[~]`
  - write a note at the top of the progress.md Notes section: what's done, what's left, which files are half-finished, any decisions made
  - commit as `step X.Y (wip): <what>`

  An unfinished sub-task must always be committed with a note, never left only in the working tree.
- **plan.md wins.** If something in plan.md is unclear or seems wrong, don't silently invent a different design. Pick the closest reading, note it in progress.md, and mention it in your final report. Real design changes need the user's agreement and then go into plan.md.
- **Hidden mode is security-relevant.**
  - Every endpoint and query that returns entries, tags, genres or counts must respect `SessionContext` and needs a normal-mode test with hidden data seeded. `HiddenModeLeakTest` enforces it: GET endpoints are discovered and called automatically (a GET with required parameters needs a `SAMPLE_QUERY` entry), every non-GET endpoint must be listed in `WRITE_ENDPOINT_TESTS` with the test that covers it.
  - Never add a code path that tells normal mode something is hidden: no 403, no "already exists" errors, no `hidden` property.
- **Secrets:** never commit `.env` or `backend/.env`. Only `.env.example` with empty values. Never print password hashes or the TMDB key in logs.
- **Final report** (the subagent's last message): sub-tasks done, tests run and their result, anything deviating from plan.md, anything left open.

## Resuming after an interruption
1. `git status`. If there are uncommitted changes, inspect them:
   - if they belong to the `[~]` sub-task and work, finish and commit them
   - if they're unclear or broken, commit them as `wip: recovered uncommitted changes` with a progress note, then fix them as the first thing in the step
   - never discard them without asking the user
2. Read the newest Notes entry in progress.md and the "Current position".
3. Continue with the coordinator loop. A `[~]` sub-task is resumed by the same step's model.

## Commands
- Run everything: `docker compose up -d --build` (the `app` service = backend + built Angular app, one origin on `127.0.0.1:8080`, config from `backend/.env`; see the Dockerfile). **Never start `app` against the real DB (`pmdb-db` / `pmdb-pgdata`) in an agent session** (it runs pending Flyway migrations on the user's data); test it with a separate project name (`-p`), a scratch override with its own volume and other ports, and a throwaway env file
- Start only the database (development): `docker compose up -d db` (data lives in the named volume `pmdb-pgdata`; never run `docker compose down -v` without asking)
- Backend: `cd backend && ./mvnw spring-boot:run` (Windows cmd/PowerShell: `mvnw.cmd`), tests with `./mvnw test` (needs Docker for Testcontainers; one class: `./mvnw -q test -Dtest=ClassName`). Test logs go to `target/surefire-reports/<class>-output.txt`, the console shows only the summary and the failures; read a log file only when a test fails. Needs JDK 21+: set `JAVA_HOME` (e.g. `export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-21.0.13.9-hotspot"; export PATH="$JAVA_HOME/bin:$PATH"`) if `java` is not on PATH. Config comes from `backend/.env` (copy of `.env.example` with the Postgres values, two BCrypt hashes, optional TMDB key); backend listens on 8080
- Frontend: `cd frontend && npm start` (normal build) or `npm run start:full` (full build; full-mode UI only shows there, log in with the full password), both on 4200 with the `/api` proxy. Tests with `npm test -- --watch=false`: the architecture check, the specs against the normal stand-ins and against the full files (`ng test --configuration full`), then both production builds and the build check (`npm run check:build` alone). While working on a sub-task use the quick runs: `npm run test:quick` (normal specs only), `npm run test:quick:full` (full specs only), one spec with `npm run test:quick -- --include src/app/<path>.spec.ts`; the full `npm test` once before the commit that ends a step or wave. Production builds: `npm run build` (normal, `dist/frontend/`) and `npm run build:full` (`dist/frontend-full/`); the Dockerfile builds and checks both and puts them on the backend's classpath (`frontend/normal/`, `frontend/full/`), and the backend serves the full one only to full sessions. A local `spring-boot:run` has no frontend builds; use `ng serve`
- Throwaway run for manual checks: `cd backend && ./mvnw spring-boot:test-run` (Testcontainers DB, test passwords, TMDB served by the WireMock fixtures in `src/test/resources/wiremock/tmdb`); never use the dev DB for manual checks. With `TMDB_LIVE_TEST=true` in front, the same run uses the real TMDB (token from `TMDB_API_KEY` or `backend/.env`)
- TMDB fixtures are recorded real responses (`__files/recorded/`, edge cases in `__files/edge/` and `mappings/edge-*`); stubs match `Authorization: Bearer .+`. Opt-in live tests: `TMDB_LIVE_TEST=true ./mvnw test -Dtest=TmdbLiveTest`; re-record: `TMDB_LIVE_TEST=true TMDB_RECORD=true ./mvnw test -Dtest=TmdbFixtureRecorder` (then fix exact-value tests if TMDB's data changed). The normal `./mvnw test` never calls the real TMDB. Never commit the token: `FixtureSecretsTest` scans `src/`, and grep the repo for the value from `backend/.env` (without printing it) before committing
- Create the password hashes: `cd backend && ./mvnw -DskipTests package`, then `java -jar target/backend-0.0.1-SNAPSHOT.jar hash-password`: asks for the normal-mode and the full-mode password (each twice, must differ) and prints the two `backend/.env` lines `APP_PASSWORD_HASH_NORMAL=...` / `APP_PASSWORD_HASH_FULL=...`; when not on a terminal it reads four lines from stdin (normal, normal again, full, full again). A password matching both hashes is refused at login like a wrong one (server-log error only)
- Backup: `scripts/backup.sh [--container NAME] [--out-dir DIR]` (defaults: `pmdb-db`, `backups/`); restore: `scripts/restore.sh [--yes] [--container NAME] [--app-container NAME] FILE` (drops and recreates the schema `public` and runs the dump in one transaction, replaces the data, asks first, refuses while `pmdb-app` runs: `docker compose stop app` first, `docker compose up -d app` after). Never run them against the dev DB while testing; use a throwaway Postgres container with its own volume (`pmdb-backup-test-*`) and remove it afterwards

(Update this section if the commands change during step 1.)
