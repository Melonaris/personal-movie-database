# Migration plan: pmdb and daily digest behind one nginx, (almost) all in Docker

Goal: Docker Desktop starts at log on and brings up everything: pmdb, the daily digest (website and daily runs) and one
nginx that routes `https://movies.test` and `https://digest.test`. The same stack runs on any Linux machine with
Docker. Only the parts that act on the user's own PC stay outside Docker: the `digest-open://` handler (open a random
file) and the Firefox extension.

Every phase ends in a working setup, so the migration can stop between phases.

## Where things stand (2026-11-18)

| Part | Now |
|---|---|
| pmdb | Already in Docker Compose since step 9.4: `db` + `app` (Spring Boot serves the Angular build), `127.0.0.1:8080`. Session cookie `Secure; HttpOnly; SameSite=Strict`. Login rate limit by `request.getRemoteAddr()`. Steps 10 (done criteria) and 11 (final review) still open. |
| Digest | Python on Windows. Two Windows tasks (`scripts/install-tasks.ps1`): `digest run` at 06:00 and after log on, `digest serve` on port 80 as `daily-digest.localhost`. Secrets from KeePassXC through a tkinter dialog, handed to jobs as environment variables. Windows notifications (`notify.py`). `digest-open://` handler in the registry (`register-open`). Firefox extension allowed only `daily-digest.localhost` / `daily-digest.com`. |

## Decisions (made before phase 1)

| # | Question | Recommendation | Why |
|---|---|---|---|
| D1 | Site names | `movies.test`, `digest.test` with HTTPS (mkcert) | `.test` is reserved and never public. HTTPS is needed anyway: pmdb's `Secure` cookie is only kept on `localhost` or HTTPS, and browser notifications need a secure page. Alternative without certificates: `*.localhost` names. |
| D2 | Where nginx and the combined compose file live | A new small repo `home-stack` (nginx config, top-level `compose.yaml` that `include:`s both apps) | nginx belongs to neither app. Each app keeps its own Dockerfile and compose file and still runs alone. |
| D3 | Digest secrets | SOPS + age: encrypted `secrets/digest.yaml` in the digest repo; age key as a Docker secret file, only in the runner | Unattended runs; the repo, image and backups alone are useless. The password-window variant (Windows helper) can be added later. |
| D4 | Digest data | Named volume `digest-data` | Once everything runs in Docker, only containers write to it. Back it up like `pmdb-pgdata`. |
| D5 | Digest notifications | A live banner on the page (Server-Sent Events): "new items, reload" | Works locally and online. Web Push (page closed) later if wanted. |

## Phase 0: Preparation

**Repos:** both · **Model:** none (manual) or sonnet, low

- 0.1 Finish pmdb steps 10 and 11 first, so the migration doesn't mix with feature work.
- 0.2 Back up: `scripts/backup.sh` for `pmdb-pgdata`; copy `daily-digest/state`, `output`, `data`, `config.toml`, `config.local.toml` to a dated backup folder.
- 0.3 Install the tools: `mkcert`, `age`, `sops` (winget).
- 0.4 Confirm D1 to D5.

**Done when:** backups exist and can be restored on a throwaway container; decisions are recorded here.

## Phase 1: nginx and HTTPS in front of pmdb

**Repos:** `home-stack` (new), pmdb · **Model:** opus · **Effort:** high (proxy trust is security-relevant)

- 1.1 Create `home-stack`: `compose.yaml` with `include: [../personal-movie-database/docker-compose.yml]` and an
  `nginx` service (`127.0.0.1:80` and `127.0.0.1:443`). Pin the nginx image version.
- 1.2 Certificates: `mkcert -install` once, then `mkcert movies.test digest.test` into `home-stack/certs/`
  (git-ignored, mounted read-only). Hosts file: `127.0.0.1 movies.test` and `127.0.0.1 digest.test`.
- 1.3 nginx config:
  - port 80: redirect everything to HTTPS
  - `movies.test`: `proxy_pass http://app:8080` with `Host`, `X-Forwarded-For`, `X-Forwarded-Proto`
  - `digest.test`: `proxy_pass http://host.docker.internal:8081` (the digest still runs on Windows; phase 2.1 moves it to 8081)
  - `default_server` on both ports: `return 444`
  - `resolver 127.0.0.11` plus variables in `proxy_pass`, so nginx starts even if a target is down and follows container restarts
- 1.4 pmdb: stop publishing `app`'s port in the combined stack (only nginx can reach it). Keep `127.0.0.1:8080` in pmdb's own compose for running pmdb alone.
- 1.5 pmdb backend behind the proxy: `server.forward-headers-strategy=native`, trusting forwarded headers **only** from
  the compose network (Tomcat `RemoteIpValve` internal proxies). The rate limiter then sees the real client address.
  Tests first: a forwarded address from a trusted proxy is used; one from anywhere else is ignored; five failures from
  one client don't block another.
- 1.6 Check `HiddenModeLeakTest` and the whole suite; update pmdb README, CLAUDE.md Commands and docs/commands.md, plan.md "Hosting as built",
  architecture.md if the config rule needs a line.

**Done when:** after a reboot, `https://movies.test` opens without a certificate warning, login keeps the cookie, deep
links work, `http://movies.test` redirects, an unknown name gets no answer, the rate limit counts per client, and all
pmdb tests are green.

**Rollback:** `docker compose up -d` in the pmdb repo as before (port 8080).

## Phase 2: Make the digest portable (still running on Windows)

**Repo:** daily-digest · **Model:** opus · **Effort:** high (secrets)

Everything here still runs through the Windows tasks, so each change can be checked in the real daily run before
anything moves into Docker.

- 2.1 Server names and port: `[server] port = 8081`, `names = ["digest.test", "daily-digest.localhost"]`, remove
  `daily-digest.com` (a real public domain). Re-run `install-tasks.ps1`. Check that writes (tick an episode, add a link,
  save) work through `https://digest.test`: nginx keeps `Host`, the `Origin` check compares against `https://digest.test`.
- 2.2 Firefox extension: allow `https://digest.test` in `manifest.json` and `options.js`, drop `daily-digest.com`,
  bump the version, repackage, reinstall.
- 2.3 Secrets through stdin instead of the environment: the runner writes each job's secrets as JSON to the job's
  stdin and closes it; a helper in `common.py` reads it once. Remove the secret-stripping environment code. Tests: a job
  gets exactly its listed secrets; none appear in the environment, the command line, logs or output (scan test).
- 2.4 SOPS instead of KeePass: `.sops.yaml` with the age public key; `secrets/digest.yaml` holding only the digest's
  secrets (the four calendar links, the C4S login); a loader that calls `sops -d` with the key file path. The runner
  decrypts per job and drops the result after the hand-over. Keep the age private key outside the repo and back it up
  (in the main KeePass). Delete `keepass.py`, `prompt.py` and the `--unlock-dialog` / `--no-unlock` options once the
  daily run has worked for a few days.
- 2.5 Live banner: `serve.py` gets an `/api/events` stream (Server-Sent Events, token-checked like the other `/api`
  calls); the runner tells the server when a run finished (a small file the server watches, or a local call); `digest.js`
  shows "New items, reload". Keep `notify.py` until phase 3 is done.

**Done when:** the Windows tasks run the digest with SOPS secrets and stdin hand-over, the page shows the banner after a
run, writes and the extension work through `https://digest.test`, and all digest tests are green.

**Rollback:** git revert in the digest repo; the KeePass database is untouched.

## Phase 3: The digest in Docker

**Repos:** daily-digest, home-stack · **Model:** opus · **Effort:** medium

- 3.1 Dockerfile: Microsoft's Playwright Python image (pinned) as the base, `uv sync --frozen`, the `sops` and
  `supercronic` binaries (pinned, checksums verified), a non-root user. Data directory from an environment variable
  (`DIGEST_DATA=/data`) instead of folders next to the code; `config.toml` mounted read-only.
- 3.2 Two services in the digest's own `compose.yaml`:
  - `digest-server`: `digest serve --port 8081`, the `digest-data` volume, **no secrets**
  - `digest-runner`: supercronic with `0 6 * * *` plus one `digest run --once-per-day` at container start; `TZ=Europe/Zurich`;
    the age key as a Docker secret (`secrets: [age_key]`, file path from a variable in a `.env`, never a Windows path in
    the compose file); `cap_drop: [ALL]`, `cap_add: [SETUID, SETGID]`, `no-new-privileges`, `read_only`, `tmpfs` for
    `/tmp` and `/run/digest`
- 3.3 Each job as its own Linux user: the runner starts jobs with `setpriv --reuid/--regid --clear-groups --no-new-privs`;
  the key is copied at start into `/run/digest/age.key` (tmpfs, `0400`, runner only). Tests: a job can't read the key,
  another job's `/proc/<pid>/environ` or its stdin.
- 3.4 Data move: stop the Windows tasks, copy `state/`, `output/`, `data/` into the `digest-data` volume (one-off
  container with the volume and a read-only bind of the old folders), compare file counts and a few checksums.
- 3.5 Open random file: the handler stays on the user's PC. Move its folder list into a client-side config next to the
  handler; the page only carries the folder id and the token. Share the token: `register-open` writes it, and the runner
  reads it from a Docker secret or config entry when it renders the page. `register-open` stays a one-time step on each PC
  the user browses from.
- 3.6 Switch over: in `home-stack`, include the digest compose file and change nginx to `proxy_pass http://digest-server:8081`.
  Unregister the Windows tasks (`install-tasks.ps1 -Remove`); keep the script until phase 4 for rollback.

**Done when:** after a reboot, without any Windows task, the page is up at `https://digest.test`, the start-up run and
the 06:00 run happen, the calendar job gets its secrets, writes and the extension work, the random-file button opens a
file, and the banner appears after a run.

**Rollback:** re-register the Windows tasks, point nginx back to `host.docker.internal:8081`; the old folders are still there.

## Phase 4: Cleanup and the Linux check

**Repos:** all three · **Model:** sonnet · **Effort:** medium

- 4.1 Remove what Docker replaced: `notify.py`, the server and run parts of `install-tasks.ps1` (keep a small client
  install script for `register-open`), the old data folders after a backup.
- 4.2 Backups: a backup script for `digest-data`, like `scripts/backup.sh` for `pmdb-pgdata`; one restore test on a
  throwaway volume.
- 4.3 Linux check: on a Linux machine or VM with Docker Engine, clone the three repos, put the age key, `backend/.env`
  and certificates in place, add the hosts entries, `docker compose up -d` in `home-stack`. Everything except the
  random-file button and the extension works without any change to the repos.
- 4.4 Docs: README per repo (what runs where, first-time setup, update with `docker compose up -d --build`, backups),
  pmdb CLAUDE.md Commands and docs/commands.md, the `home-stack` README.

**Done when:** the Linux check passes, backups and restore work for both volumes, no Windows task is left except the
`digest-open://` handler, and the docs describe the setup.

## Later: going online (not part of this migration)

- Real HTTPS certificates (Let's Encrypt) instead of mkcert.
- A real login for the digest (today the page's token is enough because only the PC can reach it).
- The age key and pmdb's `.env` values from the hosting platform's secret store; the digest runner as a scheduled job
  that gets the key only for the run.
- Web Push for notifications while the page is closed.
- Jobs may be blocked from data-center IP addresses (Playwright logins especially).
- The random-file button stays a local-only feature.
