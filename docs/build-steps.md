# Build steps

This is the executable breakdown of the build order in [plan.md](plan.md). **plan.md is the source of truth for *what* to build.** This file says *in which order*, *with which model*, and *when a step is done*.

Every step runs as **one subagent** with the model and effort given here (see the workflow in [`CLAUDE.md`](../CLAUDE.md)). Every sub-task ends with a commit, so work can be resumed at any point. Progress is recorded in [progress.md](progress.md).

| Step | Name | Model | Effort |
|---|---|---|---|
| 1 | Scaffold | sonnet | medium |
| 2 | Fields foundation | opus | high |
| 3 | Auth, hidden mode, entry CRUD, trash | fable | high |
| 3R | Refactor to a layered architecture | opus | high |
| 4 | TMDB and add flow | opus | high |
| 5 | Watch tracking | sonnet | medium |
| 6 | Dynamic search | fable | high |
| R | Review fixes (waves 1–5 of review-2026-11-18) | per wave | per wave |
| 7 | Tasks | opus | medium |
| 8 | Backup and export | sonnet | medium |
| 9 | Polish | sonnet | medium |
| 10 | Adult search switch for TMDB | opus | high |
| 11 | Final review and fixes | fable or opus (review), per wave (fixes) | high |
| 12 | Frontend split into a normal and a full build | opus | high |
| 13 | Actors (cast) | opus | high |
| 14 | Review of the actors feature | fable or opus (review), per wave (fixes) | high |
| 15 | Composer | opus (one session, no subagents: the user's choice) | high |
| 16 | Trailer | opus (one session, no subagents: the user's choice) | high |
| 17 | UI rework: one library page, slimmer navigation | sonnet | high |
| 18 | UI restyle ("Cinema night") | per sub-task: opus for the structure and the add dialog, sonnet for restyling | per sub-task |
| 19 | Demo mode | per sub-task: opus for the build split and the guard, sonnet for the rest | per sub-task |

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R, 12, 13, 14, 15, 16, 17 and 18 are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

## Step 19: Demo mode
**Source:** plan.md → Feature 10, architecture.md → "Demo build". **Model and effort:** per sub-task (below). One subagent per sub-task (consecutive sub-tasks of the same model may share one); the opus sub-tasks come first, the rest build on them. The coordinator verifies by hand (19.8) only with the demo itself.

- **19.1 Frontend demo configurations** (opus, high): `demo` and `full-demo` in `angular.json`, `tsconfig.app.json` excludes `*.demo.ts`; the slots `components/login-extras`, `components/shell-extras`, `services/shell-extras.service.ts`, `testing/extras-variant.ts` with stand-ins and first demo files (the "Demo" labels only; buttons and menu come in 19.6), wired into the login page and `app.html` / `app.ts`; npm scripts `build:demo`, `build:full-demo`, `test:quick:demo`, `check:build:demo`, the demo spec run in `npm test`; `check-architecture.mjs` rules (demo references, both demo configurations, `full-demo` = full + demo, no demo marker in shared code, `HttpClient` in `*.service.demo.ts`) with a failing-case test of each rule like the existing ones; `check-build.mjs`: demo markers in the real builds, `--demo` mode for the demo pair. Tests: both real builds byte-identical apart from the stand-ins' (empty) slots, i.e. the build check passes and finds no demo marker; the demo builds pass `--demo`; specs of the slots in the normal and the demo variant.
- **19.2 Backend demo source folder** (opus, high): Maven profile `demo` (`build-helper-maven-plugin`: demo sources, resources, test sources, test resources; system property `pmdb.demo=true` for tests); `DemoController` (`/api/demo/**`) with `POST /api/demo/session/expire` and `DemoService.expire`, as the first demo endpoint; the leak-test and repository-classification supplement (shared tests merge a demo-test resource if present, never naming a demo class); Dockerfile stages `frontend-demo`, `backend-demo`, `runtime-demo` before `runtime`. Tests: `./mvnw test` and `./mvnw test -Pdemo` both green; `ArchitectureTest` sees the demo classes in the demo run (a test that fails if none were imported with `pmdb.demo=true`); the expire endpoint in `HiddenModeLeakTest`'s demo run and its own test (the next request is 401, the session row expired); `docker build --target runtime-demo .` succeeds.
- **19.3 Startup guard and "no demo in the real build"** (opus, high): `security/DemoPasswordGuard` (both hashes must match the demo passwords); the real Dockerfile's `jar tf` check; `RealBuildHasNoDemoTest`. Tests: the demo context refuses to start with non-demo hashes (each one alone, both, an empty one) and starts with the demo ones; the real jar check fails on a planted demo file (shown once, by hand or a script test) and passes on the real jar; the real build check fails on a planted demo marker (spec or script test).
- **19.4 Compose services and `docker/demo.env`** (sonnet, medium): `db-demo` (`pmdb-demo-db`, `tmpfs`, no ports, healthcheck, `restart: "no"`) and `app-demo` (`pmdb-demo-app`, image `pmdb-app-demo`, `target: runtime-demo`, `127.0.0.1:${DEMO_PORT:-8081}`, `env_file: docker/demo.env` raw, datasource `db-demo`, `TMDB_API_KEY: ${TMDB_API_KEY:-}`, `TZ`), both in profile `demo`; `app` gets `target: runtime`; `docker/demo.env` with fixed demo credentials and the two demo hashes, a header saying these are throwaway values. Tests: `docker compose config --services` lists only `db` and `app`, and with `--profile demo` also the demo services; `docker compose --profile demo config` shows no `backend/.env` and no `pmdb-pgdata` for the demo services. No container of the real project is started.
- **19.5 Seed export file and its import test** (sonnet, medium): `src/demo/resources/demo/seed.json` (export version 4) and `seed-trash.json` with **all** the content of plan.md → Feature 10 → Test data (every minimum count and every case listed there; generate the file with a small throwaway script if that is easier, but commit only the JSON); `controller/DemoSeeder`, `DemoService.seedIfEmpty` and `reset`, `repository/DemoResetRepository`, `POST /api/demo/reset`. Tests (demo profile): the file imports cleanly into an empty DB and gives the expected counts in full mode (entries, trash, tasks, tags, genres, actors, composers) and in normal mode (hidden rows absent, counts smaller by exactly the hidden ones); a **coverage test** that asserts each minimum of the Test data list after the seed (per needs-input field at least 3 MISSING and 2 UNKNOWN; task counts in both modes, hidden tasks included; every watchthrough status and series status; hidden tags, genres, actors on visible and hidden entries; the duplicate pairs; trashed entries in both modes), so a thin seed fails; no second seed into a non-empty DB; reset wipes and seeds again and keeps the session; the reset endpoint in the demo leak run.
- **19.6 Login buttons and the Demo menu** (sonnet, medium): the demo `login-extras` (Normal, Full (hidden), Unauthenticated, and the "Demo credentials" box: both passwords, the wrong one, the demo DB name, user and password; Z2) and `shell-extras` (label, menu: Reset data, Log out, Expire session) with `shell-extras.service.demo.ts`. Specs in the demo variant: each button fills the field and submits through `LoginPage.submit` (the AuthService call with that password; the error and the limit message from the normal flow); the menu emits the ids and the service calls the endpoints and reloads; the normal and full variants render nothing in both slots.
- **19.7 Docs** (sonnet, medium): commands.md "Demo mode" (start, stop, reset, passwords, adding a helper); plan.md and architecture.md as built (drop "design, waiting for approval"); CLAUDE.md: the demo as an allowed way for agents to check things by hand next to `spring-boot:test-run` (it never touches `pmdb-db`), and the rule that demo code only goes into demo files; archive step 19 and the prompt.
- **19.8 Manual check** (coordinator): `docker compose --profile demo up -d --build db-demo app-demo`, port 8081: all three login buttons, hidden data only in Full, Reset data, a restart gives a fresh database; never start or touch `app`, `db` or `pmdb-pgdata`; `docker compose ps` afterwards shows the real services as before; stop the demo containers.

**Done when:** every sub-task is ticked; `./mvnw test` and `./mvnw test -Pdemo` are green; `npm test -- --watch=false` is green (normal, full and demo specs, the real build check and the demo build check); the real image builds unchanged and its jar and frontend builds have no demo trace (checked in the build); the manual check of 19.8 passed and the real services were untouched.

## Step R: Review fixes
**Source:** [review-2026-11-18.md](archive/review-2026-11-18.md). The user approved waves 1–5, and after them wave 6 (R24–R26, 2026-11-18). One subagent per wave, in order. Each brief contains only that wave's findings with their fix text from the review file; the subagent does not re-review the codebase.

- R.1 Wave 1, rules and docs (sonnet, medium): R1, R2, R3, R4, R5, R6, R7 (docs part; user chose a separate TMDB cache per mode, implemented in wave 2), R8.
- R.2 Wave 2, correctness and hidden mode (opus, high): R7 per-mode TMDB cache, R10, R11. R9 is won't fix (user decision: `updatedAt` changes on any update).
- R.3 Wave 3, foundations (opus, high): R12, R13, R14, R15.
- R.4 Wave 4, upper layers (opus, high): R16, R17, R18, R19, R20, R21.
- R.5 Wave 5, mechanical cleanup (sonnet, medium): R22, R23.
- R.6 Wave 6, large cross-cutting changes (opus, high), in this order: R26 (package cycle), R24 (one hidden-filter mechanism), R25 (case-insensitive label uniqueness). R25's migration is `V2__label_names_case_insensitive.sql`; step 7's rating demo moves to `V3__add_rating.sql` (coordinator decision so R25 doesn't have to wait for step 7; Flyway would reject a V2 added after V3 is applied).

Per finding: test first where behavior changes, fix, run the affected tests, set its `Status:` in the review file, commit as `review R<n>: <what>`. Per wave: full backend and frontend test suites (incl. ArchitectureTest and every leak-checklist test), tick the wave in progress.md. A fix that is bigger than its size or needs a design decision not in the review file is noted in the review file, skipped and reported. No new features; applied migrations stay untouched.

**Done when:** every finding of waves 1–6 is `done` or explicitly `won't fix`/skipped with a reason, all tests are green, and architecture.md matches any changed rules.

## Step 11: Final review and fixes
**Model:** fable or opus, high (review); per wave (fixes) · **Runs after:** step 10

- 11.1 Full read-only review of backend and frontend against CLAUDE.md, plan.md and architecture.md. Include the open items under "Review notes" in progress.md. Findings go to `docs/review-<date>.md`, grouped into waves (rules and docs → correctness and hidden mode → foundations bottom-up → upper layers → mechanical cleanup → large cross-cutting changes needing approval), each with a model and effort, the same way as the first review (step R).
- 11.2 **Stop and ask the user** which findings and waves to apply.
- 11.3 Apply the approved waves, one subagent per wave, in order. Per finding: test first where behavior changes, fix, affected tests, mark it done in the review file, commit as `review R<n>: <what>`. Per wave: full backend and frontend test suites (incl. ArchitectureTest, the frontend architecture check and every leak-checklist test). A fix bigger than its size or needing a design decision not in the review file is noted in the review file, skipped and reported. The user's plan (2026-11-19) splits it into:
  - **11.3a** Findings that need no user input, one subagent per wave, model/effort from the review file ([review-2026-11-18-final.md](archive/review-2026-11-18-final.md)): wave 1 (sonnet, medium): R27, R28, R29, R31, R32, R33, and R30 item 2 only (item 1 and the Context rewording wait for step 12.8); wave 2 (opus, high): R36, R37 (incl. the optional TZ setting); wave 3 (opus, high): R39–R42; wave 4 (sonnet, medium): R43, R44; wave 5 (sonnet, medium): R45, R46.
  - **11.3b** Findings that need the user's decision (asked one question each after 11.3a): R34, R38, R35; then applied as one wave (opus, high), answers recorded in the review file and progress.md.
  - **11.3c** After step 12: a short read-only review of only step 12's changes (opus, high), focused on hidden mode, the bundle check, serving and caching. Findings go into the final review file as R48 and up; S-sized ones are applied directly, anything larger is asked first.
- R47 (wave 6) is replaced by step 12 (build-time variant instead of a lazy chunk).

**Done when:** every approved finding is done or explicitly skipped with a reason, all tests are green, and 11.3c is done after step 12.
