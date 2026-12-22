# Commands

The everyday commands and the safety rules are in [CLAUDE.md](../CLAUDE.md) → "Commands". This file has the details
and the rarely used ones. Update it when a command changes.

## Git flow
Branches: `main` (released versions only), `develop` (integration), `feature/*` (from `develop`), `release/x.y.z` (from
`develop`), `hotfix/*` (from `main`). `main` and `develop` only take merges (`--no-ff`, `merge.ff=false`), no commits; tags
only on `main`, named `vX.Y.Z`. The image tag is the version without the `v` (git tag `v1.2.0` is `pmdb-app:1.2.0`).
- **Shared release tools:** the release script, the setup and the git hooks live in `release-tools` (a folder of my `tools` repository), expected at `$HOME/dev/git/tools/release-tools` (else set `RELEASE_TOOLS`); its README.md describes them. Here: `release.conf` (registry and image) and the two scripts that call it.
- **Once per clone:** `sh scripts/setup-git-flow.sh` sets the git flow config (`gitflow.*`, incl. `feature.finish.no-ff` so a one-commit feature still gets a merge commit), `merge.ff=false` and `core.hooksPath` to the absolute path of release-tools' `githooks/`, and creates `develop` if missing. Run it again if release-tools moves, or after running the setup of a commit from before the switch: git runs no hooks, without a warning, when the path is gone (`release.sh` then refuses to release). The hooks are `pre-commit` (no commit on `main` / `develop`, except finishing a conflicted merge), `pre-merge-commit` (into `main` only `release/*`, `hotfix/*` or `origin/main`; `pre-commit` checks the same for a conflicted merge) and `pre-push` (a tag is pushed only if its commit is on `main`). A local hook can be skipped with `--no-verify` and does not see a fast-forward (`git merge --ff` / `--ff-only`); the GitHub branch and tag rules are the protection on the server.
- **Feature:** `git flow feature start <name>`, commit, `git flow feature finish <name>` (merges into `develop`). In a worktree: `git worktree add .claude/worktrees/<name> -b feature/<name> develop`, and merge it into `develop` with `--no-ff` from a checkout of `develop`.
- **Release, all in one:** from a clean `develop` (tests run, progress note already merged): `sh scripts/release.sh all 1.4.0` = start, finish, build the image, push `main`, `develop` and `v1.4.0` to GitHub, push the image to ghcr.io, create the GitHub release page. `all` and `start` refuse an empty `Unreleased` section in `CHANGELOG.md`. `all`, `start` and `finish` refuse a version that already exists (local tag, tag on `origin`, image in the registry), `all` and `start` uncommitted changes, and `publish` never overwrites a published image. Needs once: `gh auth refresh -h github.com -s write:packages` (the `gh` token must have the `write:packages` scope; the script logs Docker in to ghcr.io with it).
- **Release, step by step:** `sh scripts/release.sh start 1.3.0` (a `release/1.3.0` from `develop`; the changelog's `Unreleased` entries get the heading `## [1.3.0] - <date>` in one commit), put the last fixes and the progress note there, `sh scripts/release.sh finish 1.3.0` (merge into `main`, annotated tag `v1.3.0`, merge back into `develop`, delete the branch, build the image), then `sh scripts/release.sh publish 1.3.0` (the pushes, then the release page). `finish` pushes nothing. A feature merged into `develop` while the release is open can land under the released changelog heading; `finish` warns, and the line is moved back to `Unreleased` on a feature branch.
- **`CHANGELOG.full.md` (manual step):** release-tools stamps only `CHANGELOG.md`. If `CHANGELOG.full.md` has entries under `## [Unreleased]`, release step by step (not `all`): after `start`, on `release/1.3.0`, add the same heading `## [1.3.0] - <date>` (the date `start` gave `CHANGELOG.md`) right below `## [Unreleased]` in `CHANGELOG.full.md` and commit it, then `finish`. Forgotten, those entries stay "Unreleased" and the full changelog page does not show them (it lists released versions only); fix it on a feature branch by moving them under the released heading.
- **Release page:** its text is the version's section of `CHANGELOG.md` as the tag has it. If only that last step failed: `sh scripts/release.sh notes 1.3.0` (an existing page is left as it is; edit it on GitHub).
- **Image:** `sh scripts/release.sh image 1.3.0` rebuilds the image of an existing tag. It is built from the tag's files (`git archive`), target `runtime`, tags `pmdb-app:1.3.0` and `pmdb-app:1.3` and the same two under `ghcr.io/melonaris/pmdb-app` (set in `release.conf`; `RELEASE_REGISTRY` overrides the registry for tests), labels `org.opencontainers.image.version` / `.revision`. Git has no hook for "tag created", so the script is the trigger. The tests are not run by the script. A package pushed to ghcr.io is private at first; set it public (or link it to the repo) under the package's settings on GitHub if wanted.
- **Hotfix:** `git flow hotfix start 1.3.1`, fix, add `## [1.3.1] - <date>` with its entries to `CHANGELOG.md` (below the `Unreleased` section) and commit, `git flow hotfix finish -m "Release 1.3.1" 1.3.1`, then `sh scripts/release.sh image 1.3.1` and `sh scripts/release.sh publish 1.3.1`. If `main` has no `CHANGELOG.md` yet (before the first release that has one), take develop's first: `git checkout develop -- CHANGELOG.md`.
- Tags `v1.1.0` (`fa15bb8`) and `v1.2.0` (`564d0bb`) were added afterwards, on the commits the images `1.1.0` / `1.2.0` were built from (their revision labels). `1.0.0` and `1.0.1` have no revision label and no tag.

## Production
Production runs from `generic-reverse-proxy` (`apps/pmdb/`), which only pulls the released image. `APP_VERSION` in
`apps/pmdb/.env` there selects the image and is the footer's version (`GET /version.json`, public, from the
container's `APP_VERSION`; empty = `development-SNAPSHOT`). `docker-compose.yml` here is only the demo.

**Never start `app` against the real DB (`pmdb-db` / `pmdb-pgdata`) in an agent session**: it runs pending Flyway
migrations on the user's data. Test it with a separate project name (`-p`), a scratch override with its own volume and
other ports, and a throwaway env file.

For development use the demo database (`db-demo`, `127.0.0.1:5433`). The real data lives in the named volume `pmdb-pgdata`; never run
`docker compose down -v` without asking.

## Backend
- Run: with the demo's settings and login, see README → "Run (development)"; listens on 8080.
- Needs JDK 21+. If `java` is not on PATH:
  `export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-21.0.13.9-hotspot"; export PATH="$JAVA_HOME/bin:$PATH"`
- Config comes from `backend/.env`: a copy of `.env.example` with the Postgres values, the login settings ("Login settings" below), the ranking's
  `APP_RANKING_TOKEN_SECRET` (at least 32 characters, e.g. `openssl rand -base64 32`; step 23) and an optional TMDB
  key. Optional, the score curve (plan.md Feature 14 "Score"): `APP_RANKING_SCORE_MEDIAN` (strictly between 1 and 10,
  default 6.0) and `APP_RANKING_SCORE_SPREAD` (above 0, default 1.0); empty or missing = the default, anything else
  invalid stops the app at startup. Restart the backend after a change (scores are computed per request, nothing to
  migrate).
- Optional, the daily check for new episodes (plan.md Feature 26; needs the TMDB key):
  - `APP_EPISODES_CRON`: when it runs, six cron fields; empty = `0 0 10 * * *` (10:00 every day), `-` = off. An invalid
    one stops the app at startup. The time and the check's "today" are the server's: set `TZ` (e.g. `Europe/Berlin`) for
    the container, which is UTC without it.
  - `APP_NOTIFY_URL` and `APP_NOTIFY_KEY`: the notification service's full intake address (`http://<host>:<port>/intake/messages`)
    and this app's key there (sender `pmdb`). Without both nothing is recorded or sent.
  - A backend started from source against a real library with a TMDB key runs the check too: set `APP_EPISODES_CRON=-`
    in `backend/.env` if it shouldn't. Tests, the throwaway run and the demo container never start it.
- Tests: `./mvnw test` (needs Docker for Testcontainers); one class: `./mvnw -q test -Dtest=ClassName`. Test logs go to
  `target/surefire-reports/<class>-output.txt`; the console shows only the summary and the failures. Read a log file
  only when a test fails.
- Demo profile (step 19): `./mvnw test -Pdemo` runs every test plus the demo tests with the demo sources compiled in
  (architecture.md → "Demo build"); switching between the two runs needs no `clean`.

## Frontend
- Dev servers: `cd frontend && npm start` (normal build) or `npm run start:full` (full build; full-mode UI only shows
  there, log in in full mode), both on 4200 with `/api`, `/dev` and `/_sso` proxied. A local backend has no frontend
  builds; use `ng serve`, and log in at http://localhost:4200/dev/login (the backend's demo profile has that page).
- Colour: without a hue the app is grey. Set `APP_THEME_HUE` (0 to 360; Movies is 10) in the backend's environment or
  `backend/.env`, for the demo in the shell or the root `.env`, then restart the backend.
- Run **one dev server at a time**: two `ng serve` (even on different ports) share the Vite cache under
  `.angular/cache` and break each other ("504 Outdated Optimize Dep", a blank page). Stop one before starting the
  other; after switching, a blank page means: restart the server.
- Full tests: `npm test -- --watch=false` runs the architecture check, the specs against the normal stand-ins and
  against the full files (`ng test --configuration full`), then both production builds and the build check
  (`npm run check:build` alone).
- Quick runs while working on a sub-task: `npm run test:quick` (normal specs only), `npm run test:quick:full` (full specs
  only), one spec with `npm run test:quick -- --include src/app/<path>.spec.ts`. The full `npm test` once before the
  commit that ends a step or wave.
- Production builds: `npm run build` (normal, `dist/frontend/`) and `npm run build:full` (`dist/frontend-full/`). The
  Dockerfile builds and checks both and puts them on the backend's classpath (`frontend/normal/`, `frontend/full/`); the
  backend serves the full one only to full sessions.

## Throwaway run for manual checks
`cd backend && ./mvnw -Pdemo spring-boot:test-run`: Testcontainers DB with the demo data, the demo's login (`/dev/login`; the
app itself has none, so without `-Pdemo` it stops), TMDB served by the WireMock fixtures in
`src/test/resources/wiremock/tmdb`. Never use the dev DB for manual checks. With `TMDB_LIVE_TEST=true` in front, the
same run uses the real TMDB (token from `TMDB_API_KEY` or `backend/.env`).

## Demo mode (step 19)
A separate copy of the app with made-up data to click through, next to the real one. Its own image (`pmdb-app-demo`),
its own database in `tmpfs` (nothing of `pmdb-db` / `pmdb-pgdata`), its own config (`docker/demo.env`, never
`backend/.env`). It is all `docker compose up` starts. Details: plan.md → "Feature 10", architecture.md →
"Demo build". The demo's score curve is set in `docker/demo.env` (`APP_RANKING_SCORE_MEDIAN`, `APP_RANKING_SCORE_SPREAD`,
empty = 6.0 / 1.0); `docker compose up -d app-demo` again picks a change up.
- **Start (the default of compose):** `docker compose up -d` (it rebuilds from the current files every time), then http://127.0.0.1:8080 (`DEMO_PORT` in
  the shell or the root `.env` changes the port).
- **Stop:** `docker compose stop app-demo db-demo`, or remove the containers with
  `docker compose rm -sf app-demo db-demo`. Always name the demo services: a plain
  `docker compose down` on the default project would stop the real `app` and `db` too, and never run
  `docker compose down -v` without asking.
- **Fresh data:** the library is seeded at startup into the empty database. **Demo → Reset data** (toolbar menu)
  wipes and seeds again without a restart and keeps the session; a restart of the two services
  (`docker compose restart db-demo app-demo`) gives a new database, since the `tmpfs` goes with the
  container. The seed has 130 live entries in normal mode (154 in full mode), plus 9 / 12 in the trash.
- **Login:** the demo has its own page, `/dev/login`, in place of the single sign-on (architecture.md → "Demo build"):
  the buttons Normal, Full (hidden) and Wrong password, or type `demo-normal` / `demo-full`. The page also lists the demo
  database's values (database, user and password `pmdb_demo`).
- **TMDB (optional):** without a key the demo has manual entries only. With `TMDB_API_KEY` set in the shell, or in a
  root `.env` that defines it, the demo uses the real TMDB (read only; what it adds lands in the demo database).
- **Tests:** backend `cd backend && ./mvnw test -Pdemo` (every test plus the demo ones; no `clean` when switching);
  frontend `npm run test:quick:demo` (demo specs only) and `npm run check:build:demo` (both demo builds and the
  `--demo` build check); `npm test -- --watch=false` runs all of it. Demo builds: `npm run build:demo`,
  `npm run build:full-demo`.
- **Adding a helper** to the Demo menu touches demo files only (menu item, service case, backend demo endpoint with its
  leak-test line): architecture.md → "Demo build".
- **Agents:** a manual check with the demo is fine (it never touches `pmdb-db`, `pmdb-app` or `pmdb-pgdata`): start only
  the two demo services by name, stop and remove them afterwards, and check that `docker compose ps` shows the real
  services unchanged.

## TMDB fixtures and live tests
- Fixtures are recorded real responses (`__files/recorded/`, edge cases in `__files/edge/` and `mappings/edge-*`);
  stubs match `Authorization: Bearer .+`. The normal `./mvnw test` never calls the real TMDB.
- Opt-in live tests: `TMDB_LIVE_TEST=true ./mvnw test -Dtest=TmdbLiveTest`.
- Re-record: `TMDB_LIVE_TEST=true TMDB_RECORD=true ./mvnw test -Dtest=TmdbFixtureRecorder`, then fix exact-value tests if
  TMDB's data changed.
- Never commit the token: `FixtureSecretsTest` scans `src/`, and grep the repo for the value from `backend/.env`
  (without printing it) before committing.

## Login settings
The app has no password of its own (architecture.md → "Login"). It needs `APP_SSO_ISSUER`, `APP_SSO_JWKS_URI` and
`APP_SSO_AUDIENCE`; production sets them in `schwiede-gitops` (`apps/pmdb/compose.yaml`), the demo in `docker/demo.env`.
Passwords and how long a login lasts are the SSO service's (`apps/sso` there).

## Backup and restore
- Backup: `scripts/backup.sh [--container NAME] [--out-dir DIR]` (defaults: `pmdb-db`, `backups/`).
- Restore: `scripts/restore.sh [--yes] [--container NAME] [--app-container NAME] FILE`. It drops and recreates the schema
  `public`, runs the dump in one transaction and replaces the data; it asks first and refuses while `pmdb-app` runs
  (`docker stop pmdb-app` first, `docker start pmdb-app` after).
- Never run them against the dev DB while testing: use a throwaway Postgres container with its own volume
  (`pmdb-backup-test-*`) and remove it afterwards.
