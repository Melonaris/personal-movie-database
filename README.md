# Personal Movie Database

A personal app for tracking watched and want-to-watch movies and series.
Angular frontend, Spring Boot backend, Postgres in Docker. See `docs/plan.md`.

## Prerequisites
JDK 21+, Node 20+ with npm, Docker.

## Configuration
1. Copy `.env.example` to `.env` (database settings for docker compose) and to `backend/.env` (backend: same Postgres values plus the hashes below). Fill in the values. Never commit them.
2. Create the BCrypt password hashes (build the jar first: `cd backend && ./mvnw -DskipTests package`):
   `java -jar backend/target/backend-0.0.1-SNAPSHOT.jar hash-password`
   It asks for the normal-mode and the full-mode password, each twice, refuses the same password for both, and prints
   the two lines `APP_PASSWORD_HASH_NORMAL=...` and `APP_PASSWORD_HASH_FULL=...`: paste them into `backend/.env` as
   printed (the file is read as a properties file). Without a terminal (piped stdin) it reads four lines in the order
   of the prompts: normal password, normal again, full password, full again. Two different passwords matter: a
   password that matches both hashes is refused at login like a wrong one, and only the server log says why.
3. Set `APP_RANKING_TOKEN_SECRET` in `backend/.env`: a random secret of at least 32 characters that signs the
   ranking's round tokens, e.g. the output of `openssl rand -base64 32`. Without it the backend refuses to start.
   Changing it only makes rounds picked before the change unsubmittable.
4. Optionally set `TMDB_API_KEY`: TMDB's **API Read Access Token** (the long JWT from your TMDB account's API
   settings, not the short "API Key"). The backend sends it as `Authorization: Bearer` and never logs it. Without it
   the app runs, and entries are added by hand.

## Run the real app (release; no longer in docker-compose.yml)
The compose file now starts only the demo. The real stack (`db` + `app`, volume `pmdb-pgdata`, `backend/.env`) was removed from it; take it from git history (`git log -p -- docker-compose.yml`, the commit before "compose starts only the demo") into a separate compose file for a release. The text below describes that stack.
```
docker compose -f <release-compose-file> up -d --build   # Postgres + the real app; open http://localhost:8080
```
The `app` service is the Spring Boot backend with the built Angular app inside the same image (`Dockerfile`: Node build,
Maven build, slim JRE 21 runtime, non-root user). Backend and frontend share one origin, so there is no CORS and the
session cookie is the same for both. Both ports are bound to `127.0.0.1` (this PC only, not the LAN): the app on 8080
(`APP_PORT` in `.env` changes it), Postgres on 5432 (`POSTGRES_PORT`).
- Configuration: the app reads `backend/.env` through `env_file` (no secrets in the image or in `docker-compose.yml`) and
  gets its database URL from compose (`db:5432`). Root `.env` supplies the `POSTGRES_*` values to the `db` service.
- Time zone: the container runs in UTC unless root `.env` sets `TZ` (e.g. `TZ=Europe/Berlin`). The app sends the
  browser's local date for viewings and watchthroughs itself; `TZ` only sets the server's "today" for API requests
  without a date.
- Update after a code change: `docker compose -f <release-compose-file> up -d --build`. Logs: `docker compose logs -f app`.
- The session cookie is `Secure`; browsers accept it on `http://localhost` and `http://127.0.0.1` (secure contexts), so
  plain HTTP works there. Do not put the app on a plain-HTTP LAN address: the login would not stick.
- **The first start against an existing database runs the Flyway migrations (V2, V3, V4) on it: back up first with
  `scripts/backup.sh`.**

## Run the demo (made-up data)
A separate copy of the app with made-up data to click through, next to the real one. It has its own database in memory
(`tmpfs`), so it never touches the real data. It is the **only** thing `docker compose up -d --build` starts: the local development and test environment.
```
docker compose up -d --build                      # open http://127.0.0.1:8080
docker compose stop app-demo db-demo                    # stop
docker compose rm -sf app-demo db-demo                  # or remove the containers
```
Prefer naming the demo services (a `docker compose down` removes every started service). The demo database is also on `127.0.0.1:5433` (`DEMO_DB_PORT`; database, user, password `pmdb_demo`) for a backend started from source. `DEMO_PORT` in
`.env` changes the port. The demo data is seeded at startup; **Demo → Reset data** in the toolbar menu reloads it. The
demo uses manual entries only unless `TMDB_API_KEY` is set (then it reads TMDB, read only). Its config is
`docker/demo.env`, not `backend/.env`. Details: `docs/commands.md` → "Demo mode".

## Run (development)
```
docker compose up -d db-demo               # only the demo Postgres (127.0.0.1:5433, tmpfs, made-up data)
cd backend && ./mvnw spring-boot:run      # Windows: mvnw.cmd spring-boot:run; http://localhost:8080 (API only)
cd frontend && npm install && npm start   # http://localhost:4200, /api proxied to the backend
```
The frontend has two builds of one codebase (docs/architecture.md → "Normal and full build"): `npm start` serves the
normal one, `npm run start:full` the full one (the only one with full-mode UI). The Docker image contains both, and
the backend serves the full build only to a full session.
Do not run both ways at once (both use port 8080): stop the `app` container with `docker compose stop app` first.
To try the Compose setup without touching the real data, use another project name and a scratch override that gives the
database a throwaway volume and other ports (`docker compose -p pmdb-test -f docker-compose.yml -f <override> up -d`),
and remove it with `docker compose -p pmdb-test down -v`.
Tests: `./mvnw test` in `backend/` (needs Docker), `npm test -- --watch=false` in `frontend/` (specs against both
builds, then both production builds and the build check).
The normal tests never call the real TMDB: they use WireMock with recorded TMDB responses in
`backend/src/test/resources/wiremock/tmdb/` (`__files/recorded/`, plus edge cases in `__files/edge/` and
`mappings/edge-*`; the adult / softcore cases there are derived from the recordings with made-up titles, never
recorded). `FixtureSecretsTest` fails if a token ever ends up in a source or fixture file.
The details are recorded with their cast, as the app asks for them (`append_to_response=credits` /
`aggregate_credits`): movies 949 (Heat), 120 (The Fellowship of the Ring), 935 (Dr. Strangelove: one actor's three
characters in one "A / B / C" text), 862 (Toy Story: voice roles), tv 1396 (Breaking Bad), 100088 (The Last of Us),
61617 (Over the Garden Wall: an animated series with episode counts and actors in several roles); movie 990200 in
`__files/edge/` is Dr. Strangelove with the actor as two credits (TMDB's other form, derived by the recorder).

## TMDB: live tests and re-recording the fixtures
Opt-in only, behind `TMDB_LIVE_TEST=true`. The token comes from `TMDB_API_KEY` in the environment or else from
`backend/.env`; it is only read when the flag is set.
```
cd backend
TMDB_LIVE_TEST=true ./mvnw test -Dtest=TmdbLiveTest                                # structure checks against the real TMDB
TMDB_LIVE_TEST=true TMDB_RECORD=true ./mvnw test -Dtest=TmdbFixtureRecorder       # re-record the fixtures
TMDB_LIVE_TEST=true ./mvnw spring-boot:test-run                                    # throwaway DB + test passwords + real TMDB
```
(PowerShell: `$env:TMDB_LIVE_TEST='true'; .\mvnw.cmd test -Dtest=TmdbLiveTest`, and remove the variable afterwards.)
The recorder writes response bodies only (no headers) and refuses to write anything that contains the token or a
JWT-shaped string; the stub mappings in `mappings/` stay hand-written and match `Authorization: Bearer .+`. TMDB's
data changes over time, so after re-recording, tests that check exact values (`TmdbClientTest`, `TmdbMapperTest`,
`TmdbApiTest`, `TmdbDiffTest`, `TmdbGenreLinkingTest`) may need updating. Check `git diff` before committing.

Never run `docker compose down -v`: it deletes the database volume.

## Backup and restore
```
scripts/backup.sh                          # dump of container pmdb-db into backups/pmdb-<timestamp>.dump
scripts/backup.sh --container NAME --out-dir DIR
docker compose stop app                    # restore.sh refuses while the app container runs
scripts/restore.sh backups/pmdb-<timestamp>.dump   # asks for confirmation; --yes skips it; --container NAME, --app-container NAME
docker compose up -d app                   # migrates the restored data to the current version, if needed
```
The scripts need Docker and run from Git Bash, WSL, Linux or macOS. `backup.sh` runs `pg_dump -Fc` inside the container and
copies the file out (no shell redirect, so the binary dump stays intact); credentials come from the container's own
environment and are never printed. `restore.sh` **replaces** the whole database: in one transaction it drops and
recreates the schema `public` and then runs the dump, so a backup made before a migration (e.g. the one before the first
start migrated the database) restores cleanly over a migrated database; if anything fails, the transaction is rolled
back and the old data stays. It refuses while the app container (`pmdb-app`, or `--app-container NAME` /
`PMDB_APP_CONTAINER`) is running; a backend started by hand (`./mvnw spring-boot:run`) must be stopped too. To restore
into a fresh volume: `docker compose up -d db`, then `restore.sh`, then `docker compose up -d app` (not `docker compose
up -d` before the restore: that starts the app, which migrates the empty database). `*.dump` files and `backups/` are
git-ignored. The in-app JSON export / import (plan.md →
Backup & export) is separate and not a substitute for a database backup.
