# Prompt: demo mode (test logins and test data in Docker)

Paste everything below the line into a new session in this repo. Run that session (the coordinator) on **Opus, high**:
it writes the design, including the security-relevant build split.

---

You are the coordinator for a new feature in the Personal Movie Database: **a demo mode in Docker Compose**: a separate
demo image, normally switched off, with its own throwaway database full of test data, one-click test logins on the login
page, and a place for demo helpers I add now and then. Follow `CLAUDE.md` exactly (coordinator loop, one subagent per
step, working rules, commits). Read first: `CLAUDE.md`, `docs/plan.md` (Hosting, Configuration & secrets, Login, Hidden
mode, Export and import), `docs/architecture.md` (especially "Normal and full build"), `docs/commands.md` ("Throwaway
run", "Password hashes"), `docs/progress.md`, `docker-compose.yml`, the `Dockerfile` and `.env.example`.

## Goal

I want to click through the real app, built the way Docker builds it, without touching my real data. One command starts
a demo copy next to the real app; its login page has buttons that log me in with test passwords; its database already
holds varied test data, including hidden entries, and starts fresh every time. The demo is its **own image**: the real
image (one image with the normal and the full build, picked by the session) stays exactly as it is and contains **no
demo code, text, data or file**, frontend or backend. The demo can only be reached by starting it through Docker.

## What I want

1. **Compose services, off by default:** `db-demo` and `app-demo` in `docker-compose.yml` under the compose profile
   `demo`, so `docker compose up -d` and `docker compose up -d --build` start only `db` and `app` as now, and
   `docker compose --profile demo up -d --build db-demo app-demo` starts the demo.
   - `db-demo`: its own container name (`pmdb-demo-db`), its data on a `tmpfs` (no named volume, so every start is a
     fresh database and nothing can ever mix with `pmdb-pgdata`), not published to the host.
   - `app-demo`: its own container name (`pmdb-demo-app`) and image (`pmdb-app-demo`, its own Dockerfile target), on
     `127.0.0.1:${DEMO_PORT:-8081}`, its datasource pointing at `db-demo`. It never reads `backend/.env` and never uses
     `pmdb-db`. Its configuration is a committed file (e.g. `docker/demo.env`) with fixed demo Postgres credentials and
     the BCrypt hashes of the two demo passwords; these are throwaway values, not secrets, and the file says so. TMDB is
     optional: without a key the demo works with manual entries only; with `TMDB_API_KEY` set in my shell it uses the
     real TMDB (only reads, and whatever it adds lands in the demo DB).
2. **Everything demo lives in demo-only sources:**
   - **Frontend:** a third Angular configuration `demo` (the normal and the full build, each plus the demo files),
     using a `*.demo.*` file next to a normal stand-in like the `.full` files: the stand-in renders nothing, shared code
     never names the demo mode, only the demo configuration's `fileReplacements` wires the demo files. The real
     builds never compile a demo file; `check-architecture.mjs` gets the matching rules and the build check also fails
     on any demo marker in the real builds. Inside the demo image the "Normal and full build" rules still hold (the
     demo's normal build has no full-mode code apart from the login buttons, which are demo-only by definition).
   - **Backend:** demo code (seeding, demo endpoints, the startup guard) in its own source folder (e.g.
     `backend/src/demo/java` and `src/demo/resources`), added to the build only by a Maven profile `demo` that only the
     demo Dockerfile target uses. The real jar has no demo class and no demo file. Demo code follows the same layer
     rules (`ArchitectureTest` covers it when the profile is on), its endpoints are under `/api/demo/**`, and
     `HiddenModeLeakTest` covers them in a demo-profile test run.
3. **Login shortcuts:** above the password field, in one row: **Normal**, **Full (hidden)** and **Unauthenticated**.
   Each fills the password field and then clicks Log in through the normal login flow (the same request, the rate
   limit, the page reload after login): Normal and Full with their demo passwords, Unauthenticated with a wrong
   password, so I see what someone without a valid password gets (the error, the rate limit after several clicks). A
   "Demo" label on the login page and in the toolbar makes it obvious which app I'm in.
4. **A place for demo helpers:** one demo slot in the app shell (stand-in renders nothing; demo file: a small "Demo"
   panel or menu in the toolbar) plus a demo controller in the backend, so that adding a helper button later means
   editing only demo files. Start with: **Reset data** (wipe and seed again), **Log out**, and **Expire session** (to
   see what happens when the 8 hours run out). Describe in `docs/architecture.md` how to add a helper.
5. **Test data:** seeded at startup of `app-demo` from a committed demo export file (the app's own export format, the
   newest file version, in the demo resources), imported through the existing import as a **full** session, so the
   seed stays valid when the schema changes (a demo test fails if the file stops importing). Only into an empty
   database. It should cover what I'd want to click through:
   - movies and series, watched, want-to-watch and watching, with seasons and episode progress
   - ratings, Unknown values, tags, genres, composers, actors with roles, trailers, posters (TMDB image URLs are fine)
   - entries with open tasks, some in the trash
   - **hidden data:** hidden entries, a hidden tag, a hidden genre and a hidden actor, so Normal vs. Full shows the
     difference at once
   - enough entries (a few dozen) that paging, sorting and search have something to do
   The demo backend refuses to start unless the configured hashes are the demo hashes, so it can never run with my real
   configuration by mistake.
6. **Docs:** a "Demo mode" section in `docs/commands.md` (start, stop, reset, the demo passwords, how to add a helper),
   the design in `docs/plan.md` (Hosting) and `docs/architecture.md`, and in `CLAUDE.md` the demo as an allowed way for
   agents to check things by hand next to `spring-boot:test-run` (it never touches `pmdb-db`), plus the rule that demo
   code only goes into demo files.

## Decide with me before building

Ask me these (with your suggestion) together with the design approval in step 1 below:
- whether `tmpfs` (fresh every start) or a demo volume (kept until I reset it) (suggestion: `tmpfs`, Reset data covers
  the rest)
- whether the demo passwords are also shown as text on the demo login page (suggestion: yes, it's a demo)

## How to proceed

1. **Design first:** write the feature into `docs/plan.md` and `docs/architecture.md`, add a new step to
   `docs/build-steps.md` with the next free step number, sub-tasks, tests and done criteria, plus the step in
   `docs/progress.md`. Show me the design and the open decisions and **wait for my approval** before any code.
2. **Model and effort per sub-task** (like step 18; list them per sub-task in `build-steps.md`, put "per sub-task" in
   the step table, and record it in progress.md under "Model choice changes"):

   | Sub-task | Model | Effort |
   |---|---|---|
   | Frontend `demo` configuration: `*.demo.*` stand-ins, `fileReplacements`, `check-architecture.mjs` and build check rules | opus | high |
   | Backend demo source folder: Maven profile `demo`, demo Dockerfile target, `ArchitectureTest` and `HiddenModeLeakTest` covering demo code | opus | high |
   | Startup guard (demo hashes only) and the checks that the real jar and real builds contain no demo code | opus | high |
   | Compose services `db-demo` / `app-demo`, `docker/demo.env` | sonnet | medium |
   | Login buttons (Normal, Full, Unauthenticated) and the demo panel (Reset data, Log out, Expire session) | sonnet | medium |
   | Seed export file and its import test | sonnet | medium |
   | Docs (`commands.md`, `plan.md`, `architecture.md`, `CLAUDE.md`) | sonnet | medium |

   The opus sub-tasks come first: the others build on the structure they set up. Adjust the split if the design
   changes the sub-tasks, and say so when you show me the design.
3. **Build** with one subagent per sub-task (or a few small consecutive sub-tasks of the same model together), with the
   model and effort listed above, otherwise as `CLAUDE.md` describes. Tests with each sub-task: the seed file imports
   cleanly and gives the expected counts in both modes (hidden rows only in full mode); the demo backend refuses
   non-demo hashes; the real jar has no demo class or file and the real frontend builds have no demo code or text
   (checked in the build, not just once); the real normal and full builds are unchanged and the build check passes;
   login page specs for the three shortcuts (fill, then submit through the normal flow) and the helper panel in the
   demo variant; the demo endpoints in the demo-profile `HiddenModeLeakTest`.
4. **Verify by hand** only with the demo itself (`--profile demo`, port 8081): all three login buttons, hidden data
   visible only in full mode, Reset data, a restart gives a fresh database. Never start or touch `app`, `db` or
   `pmdb-pgdata` while doing it, and check `docker compose ps` afterwards shows the real services as they were. Stop the
   demo containers at the end.
