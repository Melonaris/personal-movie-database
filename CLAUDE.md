# Personal Movie Database

A personal app for tracking watched and want-to-watch movies and series. Angular frontend, Spring Boot backend, Postgres in Docker.

## Read first
1. [docs/plan.md](docs/plan.md): **the source of truth for what to build** (data model, features, rules, tests).
2. [docs/build-steps.md](docs/build-steps.md): the steps with sub-tasks, model, effort and done criteria.
3. [docs/progress.md](docs/progress.md): where the build stands, plus handoff notes.
4. [docs/architecture.md](docs/architecture.md): where code goes and the layer rules.

Ideas for later are in [docs/future-features.md](docs/future-features.md): not part of any step, don't build them unless the user asks. Command details: [docs/commands.md](docs/commands.md).

## Archive: keep the working docs small
Every session pays for what it reads. Finished material goes to [docs/archive/](docs/archive/) **as soon as it is no longer needed**.
- **Don't read** `docs/archive/` unless a task really needs the history; read only the sections of plan.md and architecture.md a task names.
- **Move right away when done:** a finished step's description (build-steps.md → `archive/build-steps-done.md`) and its checklist; progress.md notes older than the current step (`archive/progress-archive.md`); a review file once all its waves are applied or skipped (`archive/review-*.md`); a built idea (`archive/future-features-built.md`); a used feature prompt (`archive/prompts/`).
- Leave a one-line pointer, fix links, and move in the commit that finishes the step or wave. plan.md and architecture.md describe the app as it is and aren't archived: keep them current and drop outdated text instead of appending.

## Architecture rules
All code follows [docs/architecture.md](docs/architecture.md), backend and frontend. In short:
- Backend packages by layer: `controller/` (thin, `dto/`, `mapper/`) → `service/` (all business rules) → `repository/` (Spring Data, `spec/`); `model/` for entities, enums, field types and plain records (incl. `SessionContext` and the `@ConfigurationProperties` records in `model/properties/`); supporting `security/`, `config/`, `exception/`. No feature packages, no package cycles: `security/` depends only on `service/` and `model/`, nothing depends on `config/`, `exception/` depends on nothing (`ApiExceptionHandler` is in `controller/`).
- DTOs only in `controller/`; services and repositories never import `controller/`; controllers never touch repositories or return entities.
- Hidden filtering has one mechanism: `VisibilitySpecs`, composed by repository methods that take a `SessionContext` passed explicitly from the controller. Rows reached through their entry (watch data, seasons; roles through `castVisibleTo`) use `VisibilitySpecs.ownerVisibleTo` / `entryVisibleTo`; aggregates are Criteria queries in repository fragments using it too. No static session lookup, no Hibernate filter.
- No repository method takes a `boolean fullAccess` (ArchUnit-checked). Documented exception: the native pg_trgm `EntryRepository.similarTitles`, reachable only through `findSimilarTitles(ctx, ...)`. Non-filtering by design: the link-only `GenreRepository.findForLinking`, `PersonRepository.findForLinking`, `ComposerRepository.findForLinking` (step 15), `FilmmakerRepository.findForLinking` (step 20) and `StudioRepository.findForLinking` / `NetworkRepository.findForLinking` (step 21), `CastRoleRepository.rolePairsOf` (the duplicate skip), the collections' link-only `CollectionRepository.reaches`, `parentsOf`, `holdersOfTrashed` and `isEmpty` (step 28, only `CollectionService`) and `remove(ctx, x)`; only the linking services call them (ArchUnit-checked). Collections' maintenance writes: `CollectionReachRepository.rebuild` (the one native `WITH RECURSIVE` write of the derived reach table) and `lock` (the advisory lock; also taken by `TrashService` on a restore), only from `CollectionService` and `ImportService` (`lock` also from `TrashService`) (ArchUnit-checked). The ranking's maintenance (step 32): `RankingMaintenanceRepository` (the ranking's advisory lock and the global rebuild after a permanent delete, unfiltered by design, answers nothing to a session) is used only by `RankingService` (ArchUnit-checked); take its lock before the collections' lock. See architecture.md → "Hidden filtering".
- No reflection on entity values; no JPQL or `EntityManager` outside `repository/`.
- Frontend by type: `models/`, `services/` (the only `HttpClient` users), `pages/<name>/`, `components/<name>/` (inputs and outputs only), `guards/`, `interceptors/`, `utils/`, `testing/`. Separate `.html` / `.scss` per page and component.
- Normal and full build (architecture.md → "Normal and full build"): full-mode UI only in designated `*.full.*` files, each replacing a normal stand-in with the same API (`fileReplacements` of the `full` configuration); shared code never names the full mode. An endpoint only full mode can use goes into a `@FullAccessOnly` controller. The build check (`frontend/scripts/check-build.mjs`) must stay green.
- Demo (step 19, architecture.md → "Demo build"): demo code only goes into demo files: frontend `*.demo.*` slots (stand-ins with the same API), wired only by the `demo` / `full-demo` configurations; backend `src/demo/*` and `src/demo-test/*`, added only by the Maven profile `demo`. Shared code never names the demo; nothing of it reaches the real image (the builds check it).
- `ArchitectureTest` enforces the backend rules; a new field follows the checklist at the end of architecture.md.
- If the rules don't cover something, pick the closest reading, note it in progress.md and architecture.md, and mention it in the final report.

## How to build: one subagent per step
The main session is the **coordinator** and writes no application code. For each step it starts **one subagent** (Agent tool) with the `model` and `effort` listed for the step in build-steps.md; this file explicitly asks for those settings. Subagents can't start subagents, so each does its whole step.

**Coordinator loop:**
1. Read progress.md, run `git status` and `git log --oneline -15`, handle leftovers first ("Resuming" below).
2. Find the next step with unchecked sub-tasks.
3. Start its subagent. The brief has: the step number and name; the instruction to read `CLAUDE.md`, the step's sections of `docs/plan.md`, the step in `docs/build-steps.md` and `docs/progress.md`; the sub-task to start at and the latest progress notes; the working rules below, verbatim.
4. When it returns, verify instead of trusting the report: progress.md updated, commits exist, tests green (`./mvnw test` in `backend/`, `npm test -- --watch=false` in `frontend/`), done criteria hold. If something is missing, start a new subagent with the same model to fix it.
5. Report the result in a few lines. Continue only if the user asked for more than one step; otherwise stop and name the next step.

If the user picks a different model for a step, use it and record it in progress.md under "Model choice changes".

## Working rules (for every subagent)
- **One sub-task at a time, in order.** After each: run the relevant tests, tick it in progress.md and update "Current position", commit everything incl. progress.md as `step X.Y: <what>`, ending the message with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. The user wants these commits to resume at any point. Never push.
- **Small, working commits.** Never leave the build broken between sub-tasks; commit intermediate working states of a large sub-task as `step X.Y (part): <what>`.
- **Stopping early or about to run out of budget:** mark the sub-task `[~]`, write a note at the top of the progress.md Notes (done, left, half-finished files, decisions), commit as `step X.Y (wip): <what>`. Never leave unfinished work only in the working tree.
- **plan.md wins.** If it's unclear or seems wrong, don't silently invent a different design: pick the closest reading, note it in progress.md and in the final report. Real design changes need the user's agreement and then go into plan.md.
- **Hidden mode is security-relevant.**
  - Every endpoint and query returning entries, tags, genres, actors, roles or counts respects `SessionContext` and has a normal-mode test with hidden data seeded. `HiddenModeLeakTest` enforces it: GET endpoints are called automatically (one with required parameters needs a `SAMPLE_QUERY` entry); every non-GET endpoint is listed in `WRITE_ENDPOINT_TESTS` with its covering test.
  - Never add a code path that tells normal mode something is hidden: no 403, no "already exists" errors, no `hidden` property.
- **Secrets:** never commit `.env` or `backend/.env`, only `.env.example` with empty values. Never print login tokens or the TMDB key in logs.
- **Tests while working:** run only the affected tests (`./mvnw -q test -Dtest=ClassName`, `npm run test:quick -- --include <spec>`); the full suites at the end of a step or wave.
- **Final report** (last message): sub-tasks done, tests run and results, deviations from plan.md, anything open.

## Resuming after an interruption
1. `git status`. Uncommitted changes: if they belong to the `[~]` sub-task and work, finish and commit them; if unclear or broken, commit as `wip: recovered uncommitted changes` with a progress note and fix them first. Never discard them without asking.
2. Read "Current position" and the newest Notes entry in progress.md.
3. Continue the coordinator loop; a `[~]` sub-task is resumed by the same step's model.

## Branches and releases (git flow)
The release script and the git hooks are shared and live outside this repository, in `$HOME/dev/git/tools/release-tools` (its README.md); here are only `release.conf` and two short scripts that call it. Change release behaviour there, not here.
- **`main` and `develop` take merges only, never commits** (the release-tools hooks refuse commits there, and merges into `main` from anything but `release/*` / `hotfix/*`). Work goes on `feature/*` branches cut **from `develop`** (`git flow feature start <name>`, or a worktree on a new branch from `develop`), then `git flow feature finish <name>` merges it into `develop` with a merge commit. Subagents commit on their feature branch as before.
- **Versions are made only on `main`** by `sh scripts/release.sh start|finish <x.y.z>` (a `release/x.y.z` branch from `develop`, merged into `main`, tagged `vX.Y.Z` there, merged back; then the image `pmdb-app:x.y.z` is built from the tag). Never tag by hand, never on another branch. A progress note about the image goes on the release branch before `finish`.
- Once per clone: `sh scripts/setup-git-flow.sh` (git flow config, `core.hooksPath`). Details and the GitHub rules: [docs/commands.md](docs/commands.md) → "Git flow". Still never push.

## Changelog
- Every feature or fix that the app's user can notice adds its lines to [CHANGELOG.md](CHANGELOG.md) under `## [Unreleased]`, on its own branch, before it is merged into `develop`.
- One line per change (`- ...`) under `### Added`, `### Changed` or `### Fixed` (add the heading if it is missing). Write what the user sees or can do, not how the code does it.
- Leave out internal work (refactoring, tests, build and release tooling, docs).
- **A feature only full mode has goes into [CHANGELOG.full.md](CHANGELOG.full.md), never into CHANGELOG.md** (the repo is public and CHANGELOG.md is the GitHub release page). Same format, under its `## [Unreleased]`; the changelog page of a full session merges it in (architecture.md → "Changelog page"). The release script stamps only CHANGELOG.md: give its entries the version heading by hand on the release branch (docs/commands.md → "Git flow").
- Don't add version headings by hand and don't edit released sections (except on a hotfix branch, which has no release script step to do it). The entries become the GitHub release page.
- This applies to subagents too: the line goes into the commit of the sub-task that makes the change visible.
- **Every** change the user can notice updates the changelog in the same commit that makes it, no exception and not "later": a normal feature or fix goes into `CHANGELOG.md`; anything about a full-mode-only feature (hiding, the second password, leaving full mode, "Only hidden", hidden collections, and so on) goes into `CHANGELOG.full.md` under the same version heading and section, never into `CHANGELOG.md`, and its wording in `CHANGELOG.md` must not hint that something is hidden. A change that touches both gets a line in each.
- Enforced: `scripts/check-changelog.sh` fails on a `feature/*` or `hotfix/*` branch that changes app code (`backend/src/main`, `backend/src/demo`, `frontend/src`, not specs) without touching a changelog file; the Stop hook in `.claude/settings.json` runs it. Run it before finishing a feature. For work the user cannot notice, put the line `Changelog: none` into one commit message of the branch.

## Commands
Details and the rare ones (TMDB fixtures and live tests, login settings, backup and restore, throwaway run): [docs/commands.md](docs/commands.md).
- **Never start `app` against the real DB (`pmdb-db` / `pmdb-pgdata`) in an agent session** (it runs pending Flyway migrations on the user's data); test with a separate project (`-p`), its own volume, other ports and a throwaway env file. Never `docker compose down -v` without asking. Manual checks only on a throwaway run (`./mvnw spring-boot:test-run`) or on the demo (`docker compose up -d` on `127.0.0.1:8080`, details in commands.md): it has its own tmpfs database and never touches `pmdb-db` / `pmdb-pgdata`; start only the demo services by name, stop and remove them afterwards (`rm -sf app-demo db-demo`), and check that `docker compose ps` shows the real services unchanged. Never on the dev DB.
- `docker compose up` starts only the **demo**, rebuilt from the current files every time, (`app-demo` on `127.0.0.1:8080`, `db-demo` on `127.0.0.1:5433`; local development and manual tests). Production runs the released image from `generic-reverse-proxy`; the footer's version is its `APP_VERSION`, no file is edited for a release.
- Backend (`backend/`): `./mvnw spring-boot:run` (`mvnw.cmd` in cmd/PowerShell; JDK 21+, see commands.md for `JAVA_HOME`); tests `./mvnw test` (needs Docker), one class `./mvnw -q test -Dtest=ClassName`; logs in `target/surefire-reports/<class>-output.txt`, read only for a failing test.
- Frontend (`frontend/`): `npm start` / `npm run start:full` (4200, `/api` proxy); run only one of them at a time (two dev servers give a blank page); all tests `npm test -- --watch=false` (both spec variants, both builds, build check); quick `npm run test:quick`, `npm run test:quick:full`, `npm run test:quick -- --include src/app/<path>.spec.ts`.
- Never commit the TMDB token: `FixtureSecretsTest` scans `src/`; grep the repo for the value from `backend/.env` (without printing it) before committing.
