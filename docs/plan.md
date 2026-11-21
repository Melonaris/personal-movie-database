# Personal Movie & Series Database — Plan

## Context
A personal app for logging movies and series you've watched or want to watch: titles, release dates, last-watched dates, where you stopped in a series, and so on. The data model should be easy to extend over time. Must-have features:
1. **Tasks for new fields:** when a new field is added to the data model, every existing entry it applies to gets an open task asking for a value.
2. **One dynamic search endpoint:** the GUI builds complex nested queries (AND/OR groups, comparisons) and a single backend endpoint turns them into SQL.
3. **Hidden entries with two passwords:** password A shows only non-hidden entries, password B shows everything. What is guaranteed (review R30, step 12): no token, cookie, response, header, count or rendered UI of a normal session reveals hidden data or whether the session is full; and nothing a normal session or a visitor without a session can load (HTML, JavaScript, CSS, file names; there are no source maps) or call (endpoints, parameters, properties) reveals that a full mode or hiding exists. The full-mode UI is a separate build that only full sessions are served, and endpoints only full mode can use answer everyone else like a path that doesn't exist. Someone who knows this repository knows the feature exists (the code is the same for everyone); see Feature 3, residual risk 5.
4. **TMDB metadata:** shown as a preview when adding an entry. You choose what to take over, and TMDB never overwrites anything on its own.

Added later: **Feature 5, actors (cast)** (step 13): actors picked from TMDB's cast, with their characters and a picture, stored once and shared by all entries.

Decisions so far:
- New fields are added at **dev time via Flyway migrations**, then the app is restarted.
- Series progress lives in a separate **watchthrough** table.
- Sessions use **opaque tokens, not JWT**.
- The app and TMDB metadata are in **English**.

> About the JWT question: a standard JWT (JWS) is only signed, not encrypted. Its payload is base64url, so anyone holding the token can paste it into jwt.io and read every claim, including a `scope`. Encrypted JWTs (JWE) exist, but for a single-user app a random opaque token that maps to a server-side session is simpler and leaks nothing. The token is just 32 random bytes. The scope lives only in the DB.

## Stack & repo layout
Empty folder → monorepo:
```
personal-movie-database/
  backend/      Spring Boot (latest 4.x / Java 21+), Maven, Spring Web, Data JPA, Security, Validation, Flyway
  frontend/     Angular (latest, standalone components + signals), Angular Material, English UI
  docker-compose.yml   postgres:17 with a named volume
  .env.example  template for .env (committed); the real .env is gitignored
  scripts/      backup.sh / restore.sh (pg_dump / pg_restore)
```
- **Runs only on your own PC.** Browsers treat localhost as a secure context, so the cookie can still use `Secure`, and no TLS setup is needed. Login rate limiting stays simple and in memory.
- **Two apps: one backend, one frontend.** In development, Angular uses `proxy.conf.json` to forward `/api` to the backend (`ng serve` on 4200, backend on 8080). If the frontend is later served from a different origin, CORS for that one origin is added then.
- **Hosting as built (step 9.4, user's decision "all in Docker Compose"):** the `app` service of `docker-compose.yml` runs the backend as a container whose image also contains the built Angular app (multi-stage `Dockerfile`; the Angular output is Spring's static resources), so frontend and API share **one origin**, `http://localhost:8080`: no CORS, same session cookie. `docker compose up -d --build` starts `db` and `app`; both ports are bound to `127.0.0.1` only. `docker compose up -d db` keeps the development setup working. The container takes its configuration from `backend/.env` (`env_file`, raw) plus the datasource URL pointing at `db`; no secrets in the image. The image holds two builds of the Angular app (step 12): the normal build for everyone without a full session (it has the login page) and the full build for full sessions, at the same URLs (architecture.md → "Normal and full build"). Spring serves the session's `index.html` for paths that are not files, so deep links work; `/api/**` is never shadowed (an unknown API path is still the bare 404, and without a session a bare 401). The session cookie stays `Secure`: browsers accept it on `http://localhost`.
- **Database persistence:** `docker-compose.yml` uses a **named volume** (`pmdb-pgdata:/var/lib/postgresql/data`), so data survives `docker compose down` and container rebuilds. Only `docker compose down -v` would delete it.

### Configuration & secrets
- `application.yml` only contains placeholders: `app.auth.password-hash-normal: ${APP_PASSWORD_HASH_NORMAL}`, `app.auth.password-hash-full: ${APP_PASSWORD_HASH_FULL}`, `app.tmdb.api-key: ${TMDB_API_KEY}`, plus the DB credentials.
- The values live in `backend/.env`, loaded via `spring.config.import: optional:file:.env[.properties]`. **`.env` is in `.gitignore`.** `.env.example` with empty values is committed as a template.
- Only **BCrypt hashes** are stored, never the passwords themselves. A small command creates them: `java -jar backend.jar hash-password` asks for the normal-mode and the full-mode password, each twice to confirm, refuses if they are the same, and prints both hashes as the two `backend/.env` lines `APP_PASSWORD_HASH_NORMAL=...` and `APP_PASSWORD_HASH_FULL=...` (to the operator's terminal only, never logged). On a console a mismatched or empty entry is asked again (three tries); when stdin is not a terminal it reads four lines in the order of the prompts (normal, normal again, full, full again) and stops with exit code 1 on any problem.
- Startup checks refuse to start if a hash is missing, isn't valid BCrypt, or both hashes are **identical strings**. They can't see two hashes of the same password: BCrypt salts every hash, so those are different strings (review R38). That case is caught at login instead: a password that matches **both** hashes is refused with exactly the same response as a wrong password (same 401, body, headers and timing, and it counts toward the rate limit), so the client learns nothing; the server log gets one error, never with the password or the hashes: "Login refused: the password matches both configured hashes (APP_PASSWORD_HASH_NORMAL and APP_PASSWORD_HASH_FULL). Create new hashes with hash-password using two different passwords." No custom error code.

## Data model (Flyway `V1__init.sql`, plus `V3` rating, `V4` saved_search and `V5` cast)
- **entry**: `id UUID` (UUIDs so gaps in sequential IDs can't hint at hidden rows), `type` (MOVIE|SERIES), `status` (WANT_TO_WATCH|WATCHED, nullable; a regular ENUM field, see Watch status), `title`, `original_title`, `release_date`, `description` (prefilled from TMDB's overview, editable), `poster_path`, `tmdb_id`, `runtime_minutes` (movies), `series_status` (series: RETURNING|ENDED|CANCELED|IN_PRODUCTION, i.e. still airing or not), `rating` (V3; 1 to 10, all types, `needs_input`; `CHECK (rating BETWEEN 1 AND 10)`), `hidden BOOLEAN NOT NULL DEFAULT false`, `deleted_at TIMESTAMP NULL` (trash), `created_at`, `updated_at`.
  - There is deliberately **no** unique constraint on `tmdb_id`: a constraint error when re-adding a hidden movie in normal mode would leak that it exists. Duplicates are caught by a soft check instead (see Feature 4).
  - Indexes: on `tmdb_id`, plus `pg_trgm` GIN indexes on `title` and `original_title` (`CREATE EXTENSION pg_trgm` in V1).
- **series_season** (series only): `entry_id` (FK, cascade), `season_number`, `episode_count`, PK (`entry_id`, `season_number`). Filled from TMDB through the preview and comparison screens. **Number of seasons** and **total episodes** are computed from these rows rather than stored, so they can never disagree. In the API and search they appear as read-only fields `seasonCount` and `totalEpisodes`.
- **genre**: `id`, `tmdb_genre_id` (unique, for matching on refresh), `name`, `hidden BOOLEAN NOT NULL DEFAULT false`. Linked via **entry_genre** (m:n), filled from TMDB.
- **tag**: `id`, `name`, `hidden BOOLEAN NOT NULL DEFAULT false`, unique on (`lower(name)`, `hidden`) (a unique index since V2, review R25; names are compared ignoring case). Linked via **entry_tag** (m:n). These are your own labels such as "comfort watch". Searchable as the `tag` field, with autocomplete in the UI.
- **Hidden genres and tags** (see Feature 3): hiding a genre or tag hides only the label, not the entries that carry it. Genres and tags have `needs_input = false`, so an entry whose only tags are hidden doesn't look different from one without tags.
- **watch_event** (movies only, enforced in the service): `entry_id`, `watched_on`, `note`. One row per viewing, so rewatches work. "Last watched" = `max(watched_on)`, exposed as a computed field that only movies have.
- **watchthrough** (series only; series have no "last watched", their progress is the watchthrough): `entry_id`, `started_on`, `finished_on`, `status` (IN_PROGRESS|FINISHED|ABANDONED), `current_season`, `current_episode`.
  - A partial unique index allows only one IN_PROGRESS row per entry.
  - Progress is checked against `series_season`, e.g. S2E5 is only valid if season 2 has at least 5 episodes. If there's no season data, free entry is allowed.
  - The UI shows progress as "S2E5 of 8 · 13/24 episodes".
- **field_definition**: `field_key PK`, `applies_to` (MOVIE|SERIES|ALL), `needs_input BOOLEAN` (whether an empty value creates a task; false for things like tags or poster, where empty is normal), `added_in_version INT`, `added_at`.
  - This is the complete list of fields. `V1__init.sql` inserts one row per base field with `added_in_version = 1`. Later migrations add rows with higher versions.
  - The version number is history only; no logic depends on it.
- **entry_unknown_field**: `entry_id` (FK → entry, `ON DELETE CASCADE`), `field_key` (FK → field_definition), PK (`entry_id`, `field_key`). A row means "this field of this entry is deliberately unknown". It may only exist while that field is null.
- **auth_session**: `token_hash` (SHA-256 of the token), `full_access BOOLEAN`, `created_at`, `expires_at`. A scheduled job deletes expired rows.
- **saved_search** (V4, Feature 2): `id UUID`, `name` (at most 100 characters, deliberately not unique: a conflict could only reveal something), `definition TEXT` (the `{filter, sort}` JSON of the search endpoint, stored as sent), `full_access BOOLEAN` (a saved search belongs to the mode that created it; normal mode only sees the ones made in normal mode), `created_at`.
- **person** (V5, Feature 5; an actor, named `person` so crew (future feature 2) can reuse it): `id UUID`, `tmdb_person_id INTEGER UNIQUE` (nullable, for a later actor added by hand; Postgres allows any number of nulls under a unique constraint), `name TEXT NOT NULL` (`CHECK (char_length(name) BETWEEN 1 AND 300)`), `picture_url TEXT` (nullable; `CHECK (char_length(picture_url) <= 2000 AND picture_url ~* '^https?://\S+$')`, the database no looser than the API, which checks more, see Feature 5 "Pictures"), `hidden BOOLEAN NOT NULL DEFAULT false`, `tmdb_profile_path TEXT` (decision D3: TMDB's profile photo, only offered as a greyscale preview in the picture input; `CHECK (char_length(tmdb_profile_path) <= 200 AND tmdb_profile_path ~ '^/\S+$')`), `created_at`. One row per actor, shared by all entries. Actors are never deleted: they stay when their entries are deleted.
- **entry_cast** (V5, Feature 5; one row per **role**: one actor playing one character on one entry, so the same actor can appear several times on one entry): `id UUID`, `entry_id` (FK → entry, `ON DELETE CASCADE`), `person_id` (FK → person, `ON DELETE RESTRICT`; nothing deletes actors), `character_name TEXT` (nullable = no character; `CHECK (char_length(character_name) <= 200)`), `voice BOOLEAN NOT NULL DEFAULT false`, `billing_order INTEGER` (TMDB's `order`, 0 = first-billed; nullable; `CHECK (billing_order >= 0)`), `episode_count INTEGER` (series only, from TMDB's `aggregate_credits`; nullable; `CHECK (episode_count >= 0)`), `tmdb_role_key TEXT` (which TMDB role this is, see Feature 5 "Source"; nullable for a role without TMDB; `CHECK (char_length(tmdb_role_key) <= 100)`), `created_at`. Indexes on `entry_id` and on `person_id`.
  - There is deliberately **no** unique constraint on (`entry_id`, `tmdb_role_key`) or (`entry_id`, `person_id`, `character_name`): a constraint error when normal mode attaches a role a hidden actor already has on that entry would reveal the hidden actor. The service skips duplicates instead (Feature 5).

### Watch status
- `status` is a **regular field** of type ENUM, with `applies_to = ALL` and `needs_input = true`, so it follows the same field-state rules as every other field:
  - WANT_TO_WATCH (your watchlist) or WATCHED → KNOWN
  - null without a marker → MISSING, so the entry gets a task "status needs input". This happens e.g. for imported entries or a cleared status.
  - null with a marker → UNKNOWN. This is allowed for consistency, but rarely useful.
- The create form and preview ask for it like any other field.
- Logging a watch event (movie) or starting a watchthrough (series) sets the status to WATCHED automatically, from WANT_TO_WATCH or from null. Doing so also removes any unknown marker.
- A series with an IN_PROGRESS watchthrough is shown as "watching". That's computed from the watchthrough, not a third stored status.
- The list has quick filters for Watchlist, Watched, Currently watching and Status needs input.

## Feature 1: Extensible fields + tasks
**One place to declare a field.** Each user-facing field on the `Entry` entity carries a custom annotation:
```java
@EntryField(key="rating", label="Rating", type=FieldType.NUMBER, appliesTo=ALL, searchable=true, min=1, max=10)
private Integer rating;
```
- **Field types:**
  - TEXT, LONG_TEXT
  - NUMBER, with optional `min`/`max`
  - DATE
  - DURATION, in minutes
  - ENUM, with its allowed values
  - BOOLEAN
  - MULTI, for tags and genres
  - read-only COMPUTED, e.g. `lastWatched`, `seasonCount`, `totalEpisodes`

  Each type defines its search operators, its input widget, and its "unknown" display.
- At startup, `FieldMetadataService` reads the `@EntryField` annotations of `Entry` (metadata only, never entity values) and builds the list of fields: key, label, type, rules, allowed operators, JPA path. Computed and joined fields such as `lastWatched`, `genre`, `seasonCount`, `totalEpisodes` and `watchthroughStatus` are registered by hand in the same service.
- `GET /api/fields` returns the field metadata. The Angular edit form, the preview screen and the query builder all render from it, so a new field appears in the UI with no frontend change (unless it needs a special widget).
- **Validation:** the backend checks the annotation rules. The frontend uses the same rules from `/api/fields` for instant feedback.
- **Adding a field is a developer task:** follow the checklist in [architecture.md](architecture.md) ("Checklist: adding a new field"), then restart. There is no runtime field editor. The migration (plus a matching `CHECK`, see the checklist):
  ```sql
  ALTER TABLE entry ADD COLUMN rating int;
  INSERT INTO field_definition (field_key, applies_to, needs_input, added_in_version) VALUES ('rating', 'ALL', true, 2);
  ```
  Every existing entry now has `rating = null` and no unknown marker, so each one gets a task automatically. Adding fields several times works the same way, with nothing else to update.
- **Removing a field:** the migration drops the column and deletes its `field_definition` row and its `entry_unknown_field` rows.
- **Startup check:** `FieldMetadataService` compares the annotated fields in code with the `field_definition` rows. If they don't match, the app refuses to start, so a forgotten `INSERT` or annotation is caught immediately. `FieldStateService` likewise refuses to start when a column or computed field has no typed accessor.

**Field states: null + explicit unknown marker.** A column always keeps its real type (an integer year stays an integer), and there are no placeholder values like 0 or "unknown":

| Value | Row in `entry_unknown_field`? | State | Display |
|---|---|---|---|
| a value | never | KNOWN | the value |
| null | yes | UNKNOWN (you confirmed it) | per-type "unknown" display, e.g. "unknown" for text, "–" for a year |
| null | no | MISSING → task | "needs input" |

- **API shape** (since step 3R; details in [architecture.md](architecture.md)): responses have typed properties (absent when empty) plus a map `fieldStates {key: KNOWN|UNKNOWN|MISSING}` for every field that applies to the entry's type, e.g. `"releaseDate": "1998-05-01", "fieldStates": {"releaseDate": "KNOWN", "description": "UNKNOWN", ...}`. Requests are typed too (`EntryRequest`): a property with a value sets it, a property sent as `null` clears it (MISSING), and a field key in `unknownFields` marks it unknown. PATCH changes only the properties present in the JSON (the request DTO records which ones were present). Field keys equal the property names, except `tag` / `genre` for `tags` / `genres`. The frontend form still works per field with `{state, value}` and converts in `utils/field-values.ts`.
- **Keeping it consistent** (`FieldStateService`, in the same transaction):
  - setting a value deletes the marker
  - marking unknown sets the column to null and inserts the marker
  - clearing a value without ticking unknown makes it MISSING again
- **Frontend:** one reusable "value or unknown" input, which is the field's normal typed input plus an "unknown" checkbox. The per-type unknown display is a formatting rule in the field list.

**Tasks are computed, not stored.** There is no task table and no generation job.
- **Open task** = a non-deleted entry with at least one MISSING field among the fields that apply to its type and have `needs_input = true`. One query with `NOT EXISTS` on `entry_unknown_field` finds them. Hidden filtering applies to tasks automatically, because they are just entries.
- **One task per entry** lists all its MISSING fields, no matter how many migrations added them.
- **Completing a task** (`PATCH /api/entries/{id}/fields`): send a value or UNKNOWN for any of the missing fields. Each field is answered on its own, so partial work is kept and the task shrinks.
- **New entries:** the create form requires every empty applicable field to be filled or ticked "unknown" before saving, so a new entry starts with no task.
- **TMDB first:** a task has a "Refresh from TMDB" button that opens the comparison screen (Feature 4), so fields TMDB knows (such as runtime) can be taken from there. Only the rest needs manual input.
- **UI:** a task inbox showing the count of missing values per field, plus a quick-fill mode: entries shown one after another, only the missing fields, Save → next.

## Feature 2: Dynamic search
`POST /api/entries/search` with a filter tree:
```json
{ "filter": { "op": "AND", "children": [
    { "field": "type", "cmp": "EQ", "value": "SERIES" },
    { "op": "OR", "children": [
        { "field": "releaseDate", "cmp": "GTE", "value": "2015-01-01" },
        { "field": "genre", "cmp": "IN", "value": ["Sci-Fi","Drama"] } ] },
    { "field": "watchthroughStatus", "cmp": "EQ", "value": "ABANDONED" } ] },
  "sort": [{ "field": "releaseDate", "dir": "DESC" }], "page": 0, "size": 50 }
```
- Backend: a sealed `FilterNode` interface (`Group` | `Condition`), deserialized polymorphically with Jackson. `SpecificationBuilder` walks the tree recursively and returns a JPA Criteria `Specification<Entry>`, built from the composable blocks in `repository/spec/` and run through `EntryRepository.findLive(ctx, spec, pageable)`, which always adds the hidden and trash filters.
- Only fields and operators listed in `FieldMetadataService` are accepted, so there is no SQL injection and no arbitrary column access. Values are converted to the field's type. Join fields use subqueries or `EXISTS`, which avoids duplicate rows.
- **Operators:**
  - comparisons: EQ, NEQ, LT, LTE, GT, GTE, BETWEEN, CONTAINS (ILIKE), IN
  - field states: **HAS_VALUE**, **IS_UNKNOWN** (marker exists), **IS_MISSING** (null and no marker). Plain IS_NULL isn't offered, because it would mix up "unknown" and "missing".
  - Comparisons such as `releaseYear < 2000` only ever see real values.
- Deleted entries (trash) are always excluded. Hidden entries are excluded in normal mode.
- The tree is capped at a maximum depth and node count.
- Frontend: a recursive `QueryGroupComponent` lets you add a condition or group, pick a field from `/api/fields`, then pick an operator and a value widget that match the field type. A plain search box can add a CONTAINS-on-title condition.
- **Saved searches** (step 9.1): a name plus the `{filter, sort}` JSON, stored as sent (`GET|POST /api/saved-searches`, `DELETE /api/saved-searches/{id}`). The filter is checked when saved, like a search that is run. **A saved search belongs to the mode that created it:** normal mode sees only the ones created in normal mode (so a full-mode search that uses the `hidden` field or names a hidden tag is never listed, loaded or deletable there, and answers like a nonexistent id), full mode sees all. Details: [architecture.md](architecture.md) → "Saved searches".

## Feature 3: Two-password hidden mode
- **Login:** checks the password against **both** hashes from config every time, so the response time is the same for either password. If either matches, the backend creates the same kind of random token and stores the session with `full_access` true or false. A wrong password gets a generic 401, and login is rate-limited. A password that matches both hashes is treated as a wrong password (see "Configuration & secrets").
- **Session length: 8 hours, fixed** from login. It doesn't extend with activity. After that you log in again. The cookie is a session cookie, so closing the browser also logs you out. Logout deletes the session row.
- **Token:** sent in an HttpOnly, Secure, SameSite=Strict cookie, so JavaScript can't read it and there is nothing to decode. A custom `OncePerRequestFilter` looks up the token hash and puts a `SessionContext(fullAccess)` in the security context.
- **Central filtering** (since step 3R): one mechanism, Specifications. `VisibilitySpecs.visibleTo(ctx)` adds `hidden = false` in normal mode, and every repository method that returns entries takes the `SessionContext` and composes it (`EntryRepository.findLive(ctx, ...)`, `findInTrash`, `deletePermanently`, ...). The search `SpecificationBuilder` goes through the same methods. (Step 3 used a Hibernate `@Filter` switched per transaction; step 3R removed it.)
- **Queries that don't go through `Entry` itself** must also join to entry and filter on `hidden`. The entity filter alone doesn't cover them. This applies to:
  - watch events and watchthroughs (e.g. "continue watching")
  - tasks
  - the trash
  - counts
  - **tag and genre lists and autocomplete:** only tags and genres used by at least one visible entry. Otherwise a tag you created in full mode would show up in normal mode.
  - **actors and roles** (Feature 5): an entry's roles join to the entry and to the actor; an actor exists in normal mode only if it is not hidden and a visible, live entry has a role of it (`VisibilitySpecs.personVisibleTo`).

  All such queries live in the repository layer and take `SessionContext` as a required parameter (labels: `VisibilitySpecs.tagVisibleTo` / `genreVisibleTo`; watch data and seasons join to the entry). An ArchUnit test checks that services only call these repositories through `SessionContext` methods.
- **Only full mode can set `hidden`.** Normal mode gets separate response DTOs that have no `hidden` property (`EntryResponse`, `LabelResponse`); full mode gets `FullEntryResponse` / `FullLabelResponse`. The request DTO is shared, but its `hidden` is read as a raw value and only interpreted for a full session (mapper and service both ignore it otherwise), so a `hidden` value sent by a normal session, even a malformed one, is dropped silently, exactly like any unknown property. An update in normal mode never touches the column. Only full mode shows the toggle.
- **Hidden genres and tags:** `genre` and `tag` have their own `hidden` flag, which only full mode can set. In normal mode, hidden genres and tags:
  - are left out of an entry's genre and tag lists
  - don't appear in autocomplete, filters, the query builder or the TMDB preview
  - aren't returned by search
  - make a search condition on them match nothing, exactly like a genre or tag that doesn't exist (no error)

  Rules that keep them from leaking in normal mode:
  - **Creating a tag** whose name matches a hidden tag creates a separate visible tag. The unique index is on (`lower(name)`, `hidden`), so there's no conflict error that would reveal it.
  - **Editing an entry's tags** only changes its visible tags. Hidden tag links stay untouched, exactly like the entry's `hidden` column.
  - **TMDB import:** a hidden genre is still linked (it's TMDB data), just not shown. TMDB genres are matched by `tmdb_genre_id`, never by name, so this also holds in normal mode and never creates a visible duplicate (details in architecture.md).

  In full mode, hidden genres and tags carry the same icon as hidden entries.
- **Full-mode indicator:** in full mode, hidden entries have a small icon (e.g. an eye-off) in lists and on the detail page. Normal mode has no such icon, so nothing hints at it.
- **Leak checklist:** in normal mode
  - the `hidden` property is left out of DTOs (separate DTO mapping, not just a null value)
  - the hide toggle, filter and icon are not rendered in the UI, and are not even in the code the browser loads: a normal session and a visitor without a session get the normal build, which a build check proves free of full-mode code, text and file names (step 12)
  - endpoints only full mode can use (hiding a tag or genre) answer exactly like an unknown path, with any method and body; full-only parameters, properties, search fields and task filters answer exactly like unknown names
  - a hidden entry returns 404, never 403
  - totals and pagination counts exclude hidden entries
  - tag and genre autocomplete only offer values that are visible themselves and used by visible entries
  - hidden genres and tags never appear in entries, lists, search results or the preview; creating a tag with the same name as a hidden one succeeds normally (a visible-flagged label that only hidden or trashed entries use is linked by name with its existing spelling: residual risk 6)
  - the duplicate check (title similarity and TMDB id) only sees visible entries, and creating a duplicate of a hidden entry succeeds normally (there is no unique constraint that could fail)
  - the trash and JSON export only contain visible entries
  - `/api/fields` leaves out the `hidden` field
  - TMDB titles flagged `adult` don't exist: the search never asks for them (`include_adult=false`) nor returns them, and their preview, comparison screen and genre linking answer exactly like an id TMDB doesn't know; the preview never carries the full-mode `hidden` pre-tick (Feature 4, step 10)
  - actors (Feature 5, step 13): a hidden actor, and an actor that only hidden or trashed entries have a role of, don't exist: they are not in any entry's cast, not in the TMDB preview's or comparison screen's cast (left out *before* the first 20 are taken, so the list doesn't get shorter), not in the export, not on person pages (D1), in actor suggestions or search results (D2; a search condition on them matches nothing, like an actor that doesn't exist); every endpoint that takes a person id answers their id exactly like an unknown id: the bare 404 in a path, D4's 400 `person.id` in a body
  - a role of a hidden actor, or of an entry the session can't see, answers 404 like a nonexistent role; normal-mode edits never list, change or remove a hidden actor's role (like hidden label links)
  - person DTOs have no `hidden` property (separate `PersonResponse` / `FullPersonResponse`); hiding an actor (`PATCH /api/people/{id}`) is full-only and answers exactly like an unknown path; its UI is only in the full build's `.full` files
  - attaching a TMDB role whose actor is hidden links it silently and never shows it (no error, no "already exists"; residual risk 4); a visible-flagged actor that only hidden or trashed entries use is linked with its existing name and picture (residual risk 7)
- Integration test: every GET or search endpoint, called in normal mode with hidden rows seeded, must return none of them.
- **Residual risks** (known, accepted or handled, not closed by the checklist; a normal-mode user can learn them only by comparing with knowledge from outside the app):
  1. **TMDB genres of a hidden genre are left out.** The TMDB preview and the comparison screen omit TMDB genres whose local genre is hidden. Anyone who knows a title's TMDB genres (from the TMDB website) sees one missing; if a visible, hand-typed genre of the same name without a TMDB id exists, the diff even lists `genre` as differing. This is inherent to "hidden genres don't appear in the TMDB preview", and accepted. The same holds for **hidden actors** (Feature 5, step 13): the preview and the comparison screen leave out cast members whose actor is hidden, so someone who knows the title's cast from TMDB sees one missing (the list is still 20 long: the next actor moves up).
  2. **TMDB response caching and timing.** The TMDB caches (search, movie, series, 1 h) were shared by both modes, so a full-mode preview made the same title answer faster in normal mode for an hour. Decision (2026-11-18): **a separate cache per mode**, so a full-mode call never populates the normal-mode cache. Implemented in review wave 2 (R7/2): every kind has a `-normal` and a `-full` cache (`CacheConfig`), selected by the `fullAccess` argument the services pass to `TmdbClient`; `TmdbApiTest.aFullModePreviewDoesNotPopulateTheNormalModeCache` checks it with a WireMock request count. Closed; the cost is that a title handled in both modes is fetched from TMDB twice.
  3. **`updatedAt` changes on any update.** A full-mode edit that only touches hidden data (a hidden tag or genre on a visible entry, or unchanged visible values) still sets the visible entry's `updatedAt`, so normal mode sees a newer timestamp and a changed `sort=UPDATED` order. Accepted (2026-11-18, review R9 won't fix): nothing records *what* changed, so the hint is negligible.
  4. **Residual risk 1 is wider than the preview.** The same fact can be learned by sending `tmdbGenreIds` directly on create or PATCH (the client knows TMDB's genre ids from TMDB): the hidden genre is linked (`GenreRepository.findForLinking`) but never shown, so the entry comes back without the genre it asked for. An import file whose genre carries the TMDB id of a hidden genre behaves the same (`LabelService.importedGenre` → `genreFor`). Nothing new is revealed beyond risk 1; accepted. **Actors** (Feature 5, step 13) widen it the same way: an `addCast` request (or an import file) naming the TMDB role of an actor that is hidden (the client knows TMDB's credits; the preview left the actor out) links the hidden actor's row (`tmdb_person_id` is unique, so there is never a visible duplicate) and the role is never shown, so the entry comes back without the role it asked for. Also a race: an actor hidden in full mode between a normal-mode preview and its save. Nothing beyond risk 1 is revealed (that the actor is hidden, never which entries it is on); accepted as the closest reading of the genre rule (approved by the user with step 13's design, 2026-11-21).
  5. **The client code and the API surface revealed that hiding exists** (review R30 item 1). Closed in step 12: the full-mode UI is a separate build served only to full sessions (the normal build's files, names and markup carry no full-mode trace, checked on every build), the frontend loads the page again whenever the session changes, in every open tab of the browser (review R52: a neutral `BroadcastChannel`, where the browser has one), and full-only endpoints and names answer like unknown ones. What remains, accepted: someone who knows this repository knows the feature exists; the normal build keeps four empty stand-ins with neutral names (`app-item-badge`, `app-entry-options`, `app-list-options`, `app-person-options`), which render nothing, and the stand-in service `PersonOptionsService`, whose `save` does nothing; and Angular Material's own code contains words like `hidden` in a generic sense (CSS `overflow: hidden`, `aria-hidden`; the build check's allowlist).
  6. **Linking a name gives an existing label's spelling, also when only hidden or trashed entries use it** (review R34, accepted as residual risk by the user 2026-11-20). Names link ignoring case (review R12) and an existing label keeps its spelling. In normal mode, linking a typed tag or genre name, an import or a TMDB genre to an existing, visible-flagged label that only hidden or trashed entries use (so autocomplete never offers it) returns that label's existing spelling: creating an entry with the tag `ZZSECRET ONLY-HIDDEN-ENTRY` comes back with `zzsecret only-hidden-entry`, and a genre `drama` that full mode gave TMDB's id 18 shows as `drama` instead of TMDB's `Drama`. Without such a label the client would get its own spelling, so a normal-mode user who guesses a name can learn that a label of that name exists and how it is spelled; never which entries use it, and never a hidden label (hidden labels are never linked by name in normal mode). Accepted; no code change. Documented by `HiddenModeLeakTest.residualRisk6LinkingANameOnlyHiddenOrTrashedEntriesUseGivesItsExistingSpelling`, `ExportImportTest.residualRisk6AnImportedNameOnlyAHiddenEntryUsesGetsItsExistingSpelling` and `TmdbGenreLinkingTest.residualRisk6ATmdbGenreOnlyAHiddenEntryUsesKeepsItsSpelling`. The rejected alternative (renaming such a label to the spelling normal mode sends) is in the review file, R34.
  7. **Linking an actor gives its existing name and picture, also when only hidden or trashed entries have a role of it** (Feature 5, step 13; the actors' version of risk 6, accepted by the user 2026-11-21: one shared picture per actor for both modes). Actors are linked by `tmdb_person_id` and keep their name and picture. In normal mode, attaching a TMDB role (or importing one) of a visible-flagged actor that only hidden or trashed entries use (so normal mode can't see the actor anywhere) links that actor, which from then on is visible (a visible entry has its role), with the picture URL full mode (or an earlier normal session) gave it. So a normal-mode user who sees a picture they never set learns that an entry they can't see (hidden or trashed) has that actor; never which entry. This is a stronger hint than risk 6's spelling, because a picture is the user's own data. Who wants an actor kept secret hides the actor itself: a hidden actor is never shown (risk 4). Alternative, not chosen (it doubles the picture for every actor): a picture per mode (`picture_full_access`, like `saved_search.full_access`), so normal mode never sees a picture set in full mode. Test: `HiddenModeLeakTest.residualRisk7LinkingAnActorOnlyHiddenOrTrashedEntriesUseGivesItsPicture`.

## Feature 4: TMDB
TMDB never writes to an entry directly. You always see what it would change and choose.

- The backend proxies TMDB so the API key never reaches the browser. It uses Spring `RestClient` with responses cached via `@Cacheable` (Caffeine, one cache per mode, see Feature 3 "Residual risks") and requests TMDB data in **English** (`language=en-US`).
- Posters load from TMDB's image CDN using `poster_path`. Show the TMDB attribution their terms require.
- **Adult titles (step 10) exist only in full mode.** TMDB flags titles `adult` (and, in the v3 responses as recorded 2026-11-18, `softcore`, on every search result and every movie and tv detail).
  - **Search:** `include_adult=true` in full mode, `false` in normal mode, taken from the `SessionContext`. Normal mode also drops any result TMDB flags `adult` should TMDB still send one. The cache is per mode (Feature 3 "Residual risks", item 2), so results never cross modes.
  - **Preview, comparison screen and genre linking:** in normal mode a title TMDB flags `adult` answers exactly like an id TMDB doesn't know: the preview's bare 404, the diff's and `tmdbGenreIds`' 400 `tmdbId` (same status, headers and body). Like TMDB's 404 it is never cached, so it costs the same TMDB request each time.
  - **Pre-tick "hidden":** in full mode the preview carries `hidden` (true when TMDB flags the title `adult` or `softcore`), and the add flow starts the hide toggle from it; the user can untick it. Normal-mode previews have no such property, also for a softcore title.
  - `softcore` alone doesn't make a title adult: a softcore title TMDB doesn't flag `adult` is an ordinary title in normal mode (search, preview), only full mode pre-ticks it. A visible entry with an adult title's TMDB id (made in full mode with the toggle unticked) is visible in normal mode like any other entry; only its comparison screen says TMDB doesn't know the id.
- `TmdbMapper` turns a TMDB response into field values:
  - **both types:** title, original title, release or first-air date, description (from TMDB's overview), poster, genres
  - **movies:** runtime
  - **series:** seasons with their episode counts (→ `series_season`) and airing status (→ `series_status`)
  - **cast** (step 13): the actors and their roles from the credits appended to the same details request (`credits` for movies, `aggregate_credits` for series); never a field, only offered for ticking (Feature 5)

**Add flow (a stepper in the UI):**
1. **Duplicate check by title:** `GET /api/entries/similar?title=&type=` uses `pg_trgm` similarity on `title` and `original_title`, above a threshold, sorted by score, and returns type and year. If there are matches, you choose "This is a new entry" or "Open the existing one".
2. **TMDB search:** `GET /api/tmdb/search?query=&type=` → you pick a result, or "Skip TMDB" for manual entry.
3. **TMDB id check:** if a visible entry with the same `tmdb_id` exists, a stronger warning appears, which you can also confirm.
4. **Preview ("blueprint"):** `GET /api/tmdb/preview?tmdbId=&type=` returns the mapped values **without saving anything**.
   - The screen shows one row per field that applies to the type: the TMDB value, an "apply" checkbox (ticked by default), and an input to overwrite it.
   - The status (Want to watch or Watched) is one of these rows. TMDB doesn't provide it, so you always choose it.
   - Fields TMDB doesn't provide (e.g. tags, or a missing runtime) must be filled in or ticked "unknown", as with any create.
   - A live preview card shows the finished entry.
   - In full mode the hide toggle starts ticked when TMDB flags the title `adult` or `softcore` (see "Adult titles" above).
   - A **Cast** section (step 13) lists the first 20 actors with their roles to tick; nothing is ticked (Feature 5).
5. **Save:** a normal `POST /api/entries` with the values you chose (and the ticked roles as `addCast`).

Both duplicate checks are **warnings, never blocks**, and in normal mode they only look at visible entries.

**Refresh (comparison screen):** `GET /api/entries/{id}/tmdb-diff` returns, per field, **your current value vs. TMDB's current value**.
- Only differing fields are highlighted, and nothing is ticked by default. Season data is compared as a whole, e.g. "TMDB now has 5 seasons, you have 4".
- You tick what to take over, and it's saved through the normal field update (taking a value also removes any unknown marker).
- Your own edits are never overwritten without asking, so the app doesn't need to store which values came from TMDB.
- A **Cast** section (step 13) offers TMDB's first 20 actors again; roles the entry already has are shown as attached, the others can be ticked and are added with the same save (Feature 5).

## Feature 5: Actors (cast)
Step 13, from the user's spec (2026-11-21; it replaces future-features.md feature 1 where they differ). When you add or refresh a movie or series from TMDB, you can pick actors from its cast and attach them to the entry, each with the character they play. The entry page shows the chosen actors with a picture. Actors are stored once and shared by all entries. TMDB never writes on its own: nothing is ticked by default.

Terms: an **actor** is a `person` row (Data model); a **role** is an `entry_cast` row: one actor playing one character on one entry. An actor can have several roles on one entry.

**Roles are not a field** (closest reading of the add-a-field checklist, architecture.md): the cast is entry data like the season rows, not a column or label field. So it has no `@EntryField`, no `field_definition` row, no `fieldStates` key, no unknown marker, and is not in `/api/fields`, the entry form, the quick fill, the list or search responses, or the comparison screen's `differing`. It behaves like `needs_input = false`: an entry without actors is normal and **never creates a task**, and an entry whose actors are all hidden looks exactly like one without actors. (Decision D2 adds a search-only field `actor`, which also has no `field_definition` row; see there.)

### Source: TMDB credits
- The credits come with the details request, not the search: `GET /movie/{id}?append_to_response=credits` and `GET /tv/{id}?append_to_response=aggregate_credits` (series: all seasons). These are the existing `TmdbClient.movie` / `series` calls with one more parameter, so the cast shares their per-mode caches, their 404 handling and the adult rule (in normal mode an adult title's cast never exists, Feature 4 "Adult titles"); the preview, the diff, the genre linking and `addCast` read the same cached response. No extra TMDB request.
- `TmdbMapper` maps the cast to `TmdbValues.cast`: a list of actors `{tmdbPersonId, name, order, roles}`, each role `{tmdbRoleKey, character, voice, episodeCount}`.
  - **Movies** (`credits.cast`, one item per TMDB credit with its `credit_id`): credits of the same person (TMDB lists an actor who plays two characters as two credits) are grouped under one actor, whose `order` is the lowest of them. No episode count.
  - **Series** (`aggregate_credits.cast`, one item per person with `roles [{credit_id, character, episode_count}]` and an `order`): one role per TMDB role, with its episode count.
  - **Several characters in one credit:** TMDB often writes them into one text, "Austin Powers / Dr. Evil". The text is split at `" / "` (space, slash, space) into one role per character (closest reading of "each character is its own row"). The **role key** (`tmdbRoleKey`) of an unsplit role is TMDB's `credit_id`; the parts of a split one are `<credit_id>#1`, `<credit_id>#2`, ... in text order. Keys are computed the same way every time, so the server resolves a key the client sends back against TMDB's data.
  - **Voice:** every `(voice)` token in a character (ignoring case; usually at the end, also in "Woody (voice) (uncredited)") is removed, spaces tidied, and the role's `voice` suggestion is true; otherwise false. Per split part. A character that is empty after this (or TMDB's `""`) is no character (null).
  - Cast items without a person id or a name are dropped. Order: `order` ascending, then name, then TMDB's own order. TMDB's other person details (`gender`, `popularity`, `known_for_department`) are not read, and the adult rule is per title; only for decision D3 the `profile_path` and the person's `adult` flag are read (a cast member TMDB flags `adult` gets no profile path).
- **Shown: the first 20 actors by billing order** (`order`, 0 = first-billed): 20 actors, each with all its roles. In normal mode, actors whose local actor (matched by `tmdb_person_id`) is hidden are left out **before** the 20 are taken (residual risk 1).

### Picking roles: preview and comparison screen
- **Preview** (`GET /api/tmdb/preview`): both shapes (normal `TmdbValuesResponse`, full `FullTmdbPreviewResponse`, same components in the same order) carry `cast`: the 20 actors as `[{tmdbPersonId, name, order, roles: [{tmdbRoleKey, character?, voice, episodeCount?}]}]`. The add stepper's preview step shows a **Cast** section: per actor its name, per role one row with an *attach* checkbox (unticked), the character as an input (prefilled with TMDB's text without "(voice)"), a *Voice* checkbox (prefilled from the suggestion) and, for series, "N episodes". You can change the character and the voice flag of a row before saving; only ticked rows are sent.
- **Comparison screen** (`GET /api/entries/{id}/tmdb-diff`): carries `cast` (the same 20 actors, filtered the same way) and `attachedRoleKeys` (the role keys of the entry's roles the session may see). An attached row shows "attached" instead of a checkbox; the others are unticked like in the preview. The cast is not part of `differing`, and the screen shows its Cast section even when no field differs. Changes TMDB made to an attached role (its character text, its order) are not offered (closest reading; such a role is edited on the entry page).
- **What the client sends back:** the ticked rows as `addCast: [{tmdbRoleKey, character, voice}]` in the same request as the rest: `POST /api/entries` from the add flow, `PATCH /api/entries/{id}` from the comparison screen (`PATCH /api/entries/{id}/fields` takes the same request). A typed request DTO with Bean Validation: at most 200 items, `tmdbRoleKey` required and at most 100 characters, `character` at most 200 (trimmed; blank = no character), `voice` a boolean (absent = false). `addCast` is no field (like `seasons`): it only **adds** roles and never changes or removes one.
- **The server decides the rest from TMDB:** it reads the credits of the entry's TMDB title again (the cached details request, in the session's mode; with the request's `tmdbId` on create), resolves every key, and takes the actor's TMDB person id and name, the billing order and the episode count from TMDB. The client only decides which roles, the character text and the voice flag. Errors, all checked before anything is written (the whole create or update fails, as with every other validation error): `addCast` without a TMDB id on the entry → 400 `addCast` "needs the entry's TMDB id"; a title TMDB doesn't know (in normal mode also an adult one) → 400 `tmdbId`, like `tmdbGenreIds`; a key that is not a role of this title on TMDB → 400 `addCast[3].tmdbRoleKey`. TMDB unreachable → 503 and nothing saved. Any role of the title is accepted, not only those of the first 20 actors (so a later "show more" needs no backend change).
- **Linking:** the actor is found by `tmdb_person_id` whether it is hidden or not (`PersonRepository.findForLinking`, link-only like `GenreRepository.findForLinking`; never returned), otherwise created with TMDB's name. An existing actor keeps its name and picture (TMDB's later renames are not taken over). A key the entry already has a role for (any role, also a hidden actor's) is skipped silently, and a key repeated in one request counts once: no "already exists", no constraint error.

### Entry page
- `GET /api/entries/{id}/cast` → the entry's roles the session may see: `[{id, person: {id, name, pictureUrl?, tmdbPersonId?, tmdbProfilePath?}, character?, voice, order?, episodeCount?}]` (full mode: `person` also has `hidden`), sorted by billing order (none last), actor name ignoring case, character, id. A separate call, like the watch events, so the entry, list and search responses don't change.
- **Edit a role:** `PATCH /api/entries/{id}/cast/{roleId}` `{character?, voice?}` with PATCH semantics (only present properties change; `character` `null` or blank removes it; trimmed; at most 200) → the role. **Remove a role:** `DELETE /api/entries/{id}/cast/{roleId}` → 204; the actor stays. Both answer 404 for an entry the session can't see (hidden, trashed, nonexistent), a role of another entry, a nonexistent role, and in normal mode a hidden actor's role.
- **UI:** a "Cast" section on the detail page: per role the actor's picture (or the stand-in), name, "as <character>", a "voice" mark, for series "N episodes"; *Edit* (character input and Voice checkbox, Save / Cancel) and *Remove* (asks first). Empty section text: "No actors yet. Add them from TMDB on the comparison screen." (only for entries with a TMDB id). Below the list the form to add an actor by hand (D4).

### Pictures by URL
- An actor's picture is an image URL you enter: `PUT /api/people/{id}/picture {pictureUrl}` sets or changes it (→ the person), `DELETE /api/people/{id}/picture` removes it (→ 204). 404 for an actor the session can't see.
- **The URL rule** (service and Bean Validation, the database's CHECK as a backstop): `http` or `https` (ignoring case), absolute with a host, no user info (`user:password@`), no spaces or control characters, a valid URI (no `"<>\^`{|}`, `[ ]` only in the host, `%` only as an escape), at most 2000 characters; otherwise 400 `{"errors": {"pictureUrl": "must be an http or https URL of at most 2000 characters"}}`. The frontend checks the same rule for instant feedback (`utils/picture-url.ts`). The backend never fetches the URL.
- One picture per actor, shown everywhere the app shows that actor (the entry page of every entry with a role of it, the person page (D1) and the actor suggestions (D2)).
- **Rendering** (`components/person-picture`): an `<img>` with `referrerpolicy="no-referrer"`, `loading="lazy"` and the name as `alt`. A broken image (its `error` event) falls back to the stand-in. **Without a picture** a stand-in graphic (a neutral person icon) is shown as a button; clicking it opens the URL input (prefilled with the broken URL when that is why the stand-in shows). **With a picture:** *Change picture* and *Remove picture*. The browser loads the image from the host in the URL; that host sees the browser's IP address, but no referrer.

### Hiding an actor
- `person.hidden`, set **only in full mode**: `PATCH /api/people/{id} {"hidden": true|false}` in a `@FullAccessOnly` controller (`FullAccessPersonController`). For a normal session and without a session the path doesn't exist (the unknown path's bare 404 / 401 for any method and body; listed in `HiddenModeLeakTest.FULL_ONLY_ENDPOINTS`). No normal endpoint uses the path `/api/people/{id}` itself (the picture is `/api/people/{id}/picture`, the person page `/api/people/{id}/entries`), so the normal handler mapping never answers it with a 405.
- Hiding an actor hides only the actor and its roles, never the entries.
- **Full-mode UI** (architecture.md → "Normal and full build"; the step's design note 13.1 adds the details there): the existing `item-badge` slot shows the eye-off icon on an actor whose `person` carries `hidden: true` (no change to the slot: it already renders from the data). A new slot `components/person-options` (normal stand-in renders nothing; full: a "Hidden" toggle on the actor in the entry page's cast, and on the person page (D1)) emits the change; the page saves it through `services/person-options.service.ts` (stand-in: a no-op with a neutral name; full: `PATCH /api/people/{id}` with `{hidden}`). The call needs its own `.full` service because the endpoint and its body only exist in the full build; so `frontend/scripts/check-architecture.mjs` must also allow `HttpClient` in `services/*.service.full.ts` (closest reading of "HttpClient only in services/"). The texts use the word "Hidden" and the names stay neutral, so the build check's markers already cover them; any new full-mode name or text without a marker word gets a marker added.
- **In normal mode an actor doesn't exist** if it is hidden, **or if no visible, live entry has a role of it**. That is what "reachable only through hidden entries" means: only hidden entries, only trashed entries, or a mix of both have its roles (a trashed entry counts like a hidden one, as for labels). `VisibilitySpecs.personVisibleTo(ctx)`: not hidden **and** `EXISTS` a role on an entry that is not deleted and visible to the session. Every endpoint that takes a person id answers such an id exactly like an unknown id: the bare 404 in a path, D4's 400 `person.id` "is not a known actor" in a body. The roles normal mode is shown come from entries it can see and have an actor that is not hidden (`VisibilitySpecs.castVisibleTo(ctx)`).
- Normal-mode edits never touch a hidden actor's roles (they are not listed, and editing or removing one is a 404), like hidden label links.
- TMDB: the preview and the comparison screen leave out cast members whose actor is hidden, before the first 20 are taken (`PersonRepository.tmdbPersonIdsHiddenFrom(ctx, ids)`, like the genres).
- **Normal-mode linking of an existing actor by TMDB person id** (closest reading, the genre rule of Feature 3 and residual risk 6): `addCast` and the import link the existing actor row whether it is hidden or not, never a visible duplicate (`tmdb_person_id` is unique; a second row per mode, like tags' (name, hidden), would mean merging on every hide). A **hidden** actor's role is then attached but never shown in normal mode. The preview never offers it, so only a hand-made request, an import file or a race with hiding does this (residual risk 4). A **visible-flagged** actor that only hidden or trashed entries use is linked and from then on visible (a visible entry now has its role), with its existing name and picture (residual risk 7, the stronger case; accepted by the user 2026-11-21). The person's TMDB `adult` flag plays no part (an adult title's cast never reaches normal mode).

### Trash
Moving an entry to the trash keeps its roles (restore brings them back); they are not shown anywhere, and an actor only trashed entries use doesn't exist in normal mode. Deleting permanently removes the entry's roles (`ON DELETE CASCADE`); the actors stay, also without any role left (they keep their picture and hidden flag for a later entry; no clean-up).

### Export and import
- The export file becomes **version 2**: `{version: 2, exportedAt, people: [...], entries: [...]}`. `people` are `{id, tmdbPersonId?, name, pictureUrl?, tmdbProfilePath?}` (full mode also `hidden`); every entry gets `cast: [{person, character?, voice, order?, episodeCount?, tmdbRoleKey?}]`, where `person` is the `id` of an item in `people` (the actor's UUID; only a reference inside the file).
  - **Normal mode** exports only the roles it can see (on exported entries, actor not hidden) and only the actors those roles use, without a `hidden` property (`ExportPerson` vs `FullExportPerson`).
  - **Full mode** exports every role of the exported entries and **every** actor, also those without a role or with roles only on trashed entries (the trash isn't exported), so every actor's picture and hidden flag survive a round trip.
- **Import** accepts version 1 (no `people`, no `cast`) and version 2. Actors: a file actor with a `tmdbPersonId` is linked to the existing actor of that TMDB id (hidden or not, like `addCast`) or created; one without is always created new (names are not unique; no matching by name). A created actor takes the file's name, picture (the URL rule applies) and, only for a full session, `hidden` (read raw like an entry's, ignored in normal mode). An existing actor is never changed (it keeps its name, picture and flag: "nothing existing is ever changed"). Roles: `person` must name an actor of the file (400 `entries[3].cast[0].person`), the same limits as `addCast` and the role edit, `episodeCount` (at least 0) only for series, `order` at least 0; a repeated `tmdbRoleKey` on one entry counts once. 400 keys follow the existing positions (`people[2].pictureUrl`). The preview reports nothing new about actors.
- Round trip: export, wipe, import gives the same actors (name, TMDB id, picture, TMDB profile path, hidden flag) and roles (character, voice, order, episode count, role key).

### Decisions D1–D4 (the user approved the design on 2026-11-21)
Also approved with the design: the normal-mode linking of an existing actor by TMDB person id even when it is hidden, never duplicated (like TMDB genres; residual risk 4), and residual risk 7 (one shared picture per actor for both modes).

- **D1: a person page. Decision: yes.**
  - Route `/people/:id` (`pages/person/`), `GET /api/people/{id}/entries` → `{person, entries: [{entry, roles: [{id, character?, voice, order?, episodeCount?}]}]}`: every live entry the session can see with a role of the actor, each in the session's shape (`EntryView`), sorted by release date (newest first, none last), then title. 404 for an actor the session can't see (hidden, or only on hidden or trashed entries), so it lists only visible entries and never a count of others. The actor's name on the entry page links to it; the picture can be set there too. Leak test: `GET /api/people/{id}/entries` is discovered automatically; the seed's hidden and only-hidden actors must answer 404.
- **D2: an "actor is …" condition in the search builder. Decision: yes.**
  - A hand-registered **search-only** field `actor` (label "Actor", type MULTI, `appliesTo` ALL; operators EQ, NEQ, IN, HAS_VALUE, IS_MISSING like `tag`), with a new `FieldMetadata.searchOnly` flag: it is in `/api/fields` for the query builder, but not stored (no `field_definition` row; the startup check treats it like a computed field), not in `fieldStates`, the forms, the detail rows, tasks, export or sorting. `SpecificationBuilder`: `EXISTS` a role of the entry whose actor is visible to the session (normal mode: not hidden) and whose name equals the value ignoring case; a hidden actor matches nothing, exactly like a name no actor has. Names are not unique, so "actor is Chris Evans" matches either actor of that name. Suggestions: `GET /api/people?q=&limit=` (actors the session can see, name contains `q`, sorted by name; `PersonRepository.search(ctx, …)`), used by the query condition's value input like the tag suggestions (`labelSuggestions` style). Saved searches store the name like a tag name.
- **D3: TMDB's profile photo. Decision: the user's own design** (2026-11-21): "it previews the image on tmdb (in greyscale) and i can chose to apply it or to keep empty or to enter my own url to an image and it will then use what i chose in the future when showing the actor".
  - **Stored:** `person.tmdb_profile_path` (Data model), TMDB's `profile_path`, set from TMDB when the actor is created from a TMDB role (`addCast`) and kept as it is by a later link (an existing actor is never changed); the import takes it from the file for an actor it creates. It is never shown by itself and is never the picture.
  - **Not for adult cast members** (closest reading of "normal mode leaves out the profile path for people TMDB flags `adult`"): the actor row is shared by both modes and doesn't store TMDB's person flag, so the profile path of a cast member TMDB flags `adult` is never stored, in either mode. Such an actor gets no preview; a URL can still be entered by hand.
  - **The picture input** (`components/person-picture`, on the entry page's cast and the person page): when it is open (the stand-in clicked, or *Change picture*) and the actor has a TMDB profile path, it shows TMDB's photo (`https://image.tmdb.org/t/p/w185<path>`) as a **greyscale preview** (CSS `filter: grayscale(1)`; `referrerpolicy="no-referrer"`; the image is in the DOM only while the input is open, so nothing loads before), with three choices: **Use TMDB photo** (the actor's picture becomes that URL, through the normal `PUT /api/people/{id}/picture`), **Keep empty** (closes the input, nothing changes; the stand-in stays; *Cancel* when the actor already has a picture) and **your own URL** (the input's URL field and Save). From then on the chosen picture, or the stand-in, is what the app shows everywhere for that actor, in colour; nothing is applied without the user choosing. A preview that fails to load is left out (the other two choices stay).
  - **API:** the roles' `person` (and the person page's `person`, the actor suggestions) carry `tmdbProfilePath` when the actor has one. The TMDB preview's and the comparison screen's cast don't (no photos in the picking lists, so a preview doesn't load 20 photos).
- **D4: adding an actor by hand. Decision: yes, now.**
  - `POST /api/entries/{id}/cast {person: {id} | {name}, character?, voice?}` → 201 with the role: an existing actor by id (only one the session can see: `personVisibleTo`, else 400 `person.id` "is not a known actor", like an unknown id) or a new actor by name (always created new, no name matching, so normal mode can't learn a name that only hidden entries use; 1 to 300 characters, trimmed). Exactly one of `id` and `name` (400 `person` otherwise). Works on every entry the session can see, with or without a TMDB id; the role has no role key, order or episode count. No duplicate check (a hand-made role is the user's choice). 404 for an entry the session can't see.
  - A form in the Cast section: an actor input with suggestions (D2's `GET /api/people`; picking one sends its id, typing a new name creates an actor), character, Voice, Add. Listed in `WRITE_ENDPOINT_TESTS`. The schema already allows it (`tmdb_person_id`, `tmdb_role_key` and `billing_order` are nullable), and export and import carry actors without a TMDB id.

### As built (step 13): closest readings
Details of the build that the text above leaves open (also in progress.md, Session 31):
- **Voice per split part**, as written: TMDB's "Shark / Rocky Gibraltar (voice)" suggests voice only for "Rocky Gibraltar"; the user changes the Voice checkbox before saving.
- **TMDB lists an actor with several characters as one "A / B" text** in every title checked (2026-11-21); the other form (one person, two credits) is a fixture derived from Dr. Strangelove (movie 990200).
- TMDB cast items without a `credit_id` are dropped too (no role key could be built); names are cut to 300 and characters to 200 characters (the CHECKs).
- `addCast` on an update is resolved against the TMDB id the entry has *after* the update; an update with `addCast` changes `updatedAt` (like residual risk 3); role edits, removals and roles added by hand don't.
- Bean Validation errors of `addCast` and of the import's `people` keep their position (`addCast[3].tmdbRoleKey`, `people[2].name`).
- The role response is one DTO, `CastRoleResponse`, carrying its actor in the session's shape (`PersonResponse` / `FullPersonResponse`), instead of two role DTOs.
- D2's `searchOnly` flag is a field kind of its own (`FieldKind.SEARCH`, `FieldMetadata.searchOnly()`); `actor` is in `/api/fields` as `readOnly`, so the forms leave it out.
- The import creates every actor of the file (also one without a role in the file), so a full-mode round trip keeps roleless actors; in normal mode such an actor doesn't exist anyway.
- The comparison screen's Cast section shows even when no field differs, and "Take over selected" then saves only `addCast`.
- One place reads a TMDB title for the session (`service/TmdbTitles`), used by the preview, the diff, the genre linking and `addCast`.

## Trash
- Deleting an entry sets `deleted_at` (soft delete). Deleted entries disappear from lists, search, tasks, duplicate checks and counts.
- The trash view lists deleted entries with **Restore** and **Delete permanently**. Permanent deletion asks for confirmation and removes the entry with all its watch events, watchthroughs, seasons, tags, markers and roles (step 13) via `ON DELETE CASCADE`; the actors stay. **Empty trash** does this for everything in the trash. A trashed entry keeps its roles until then (Feature 5 → "Trash").
- Hidden filtering applies to the trash too.

## Backup & export
- **Database backup:** `scripts/backup.sh` runs `pg_dump` against the Docker container into a timestamped file. `scripts/restore.sh` restores one.
- **In-app JSON export:** `GET /api/export` downloads all entries with their watch events, watchthroughs, seasons, tags, genres, unknown markers and (step 13, file version 2) roles, plus the actors with their picture URL (Feature 5 → "Export and import"). Normal mode exports only visible entries without a `hidden` property. Full mode exports everything, including `hidden`.
- **In-app JSON import:** `POST /api/import` previews first (how many entries, which look like duplicates), then imports on confirmation. In normal mode, `hidden` in the file is ignored, as with every other write.
  - As built (step 8): `POST /api/import/preview` and `POST /api/import` take the same body (the export file, plus `skip` positions for the import). Entries are always created as new ones; a field the file leaves empty stays MISSING (a task). Duplicates are reported with the add flow's check (same TMDB id or similar title) and only against what the session may see, so normal mode never learns of a hidden entry; they are a warning and the user can skip them. The export leaves out the trash. Details: [architecture.md](architecture.md) → "Export and import".
  - The backup scripts take the container and output directory as options (`--container`, `--out-dir`); `restore.sh` asks before it overwrites unless `--yes`.
  - `restore.sh` (review R35) replaces the whole database in **one transaction**: drop and recreate the schema `public`, then the dump (made SQL with `pg_restore` first, so a damaged file fails before anything is touched); any error rolls back and the old data stays. So a backup made before a migration restores cleanly over a migrated database: the later tables go too, `flyway_schema_history` is the dump's, and the next app start migrates again. It refuses while the app container (`pmdb-app`, `--app-container NAME`) runs. Fresh volume: `docker compose up -d db`, the restore, `docker compose up -d app`.

## Build order
> The detailed, executable version of this order (with sub-tasks, models, effort and done criteria) is in [build-steps.md](build-steps.md). Progress is tracked in [progress.md](progress.md).

1. **Scaffold:** monorepo, docker-compose Postgres with the named volume, Spring Boot + Flyway V1, `.env` handling and `hash-password`, Angular shell with routing and Material, dev proxy.
2. **Fields foundation:** field registry (now `FieldMetadataService`), `field_definition`, field types and validation, field states with unknown markers, the "value or unknown" input, `/api/fields`.
3. **Auth + hidden filtering + Entry CRUD + trash.** Built early because adding the filter to every query later is error-prone. Includes list (with watchlist / watched filters) and detail pages, and the full-mode icon.
4. **TMDB + add flow:** duplicate check, TMDB search, preview screen, comparison screen for refresh, series seasons and airing status.
5. **Watch tracking:** watch events, watchthroughs (start, update progress with season checks, finish or abandon), automatic status change, "continue watching" view.
6. **Dynamic search** endpoint + query builder UI.
7. **Tasks:** task inbox and quick-fill. Demo it by adding a `rating` field with a migration (version 3; version 2 is the case-insensitive label-name migration from review finding R25).
8. **Backup & export:** backup scripts, JSON export and import.
9. **Polish:** saved searches, final ports and hosting setup for backend and frontend.
10. **Adult search switch for TMDB:** adult titles only in full mode (Feature 4, "Adult titles").
11. **Final review and fixes** (archive/review-2026-11-18-final.md).
12. **Frontend split into a normal and a full build** (architecture.md → "Normal and full build").
13. **Actors (cast):** Feature 5 (migration V5, TMDB credits, picking roles on the preview and the comparison screen, the entry page's cast with pictures, hiding actors, export and import), plus decisions D1–D4 (all approved 2026-11-21).
14. **Review of the actors feature** and the approved fixes.

## Key files
Layout and rules: [architecture.md](architecture.md). Backend under `backend/src/main/java/com/pmdb/`, frontend under `frontend/src/app/`. Files of later steps are marked *(step n)*.
- `docker-compose.yml`, `.env.example`, `.gitignore`, `scripts/backup.sh`, `scripts/restore.sh` *(step 8)*
- `backend/src/main/resources/application.yml`, `db/migration/V1__init.sql`
- `model/entity/Entry.java` (with the `@EntryField` annotations), `model/field/EntryField.java`, `FieldType.java`, `FieldMetadata.java`, `model/EntryInput.java`, `EntryWithStates.java`
- `service/FieldMetadataService.java`, `FieldStateService.java`, `EntryService.java`, `LabelService.java`, `TrashService.java`, `AuthService.java`, `ComputedValuesService.java`
- `repository/EntryRepository.java`, `TagRepository.java`, `GenreRepository.java`, the watch-data repositories; `repository/spec/VisibilitySpecs.java`, `EntrySpecs.java`, `LabelSpecs.java`
- `controller/EntryController.java`, `TrashController.java`, `LabelController.java`, `FieldController.java`, `AuthController.java`; `controller/dto/<resource>/`, `controller/mapper/` (MapStruct)
- `security/SessionAuthFilter.java`, `SessionContextArgumentResolver.java`, `HashPasswordCommand.java`, `PasswordHashStartupCheck.java`; `model/SessionContext.java`; `service/LoginRateLimiter.java`, `SessionTokens.java`; `controller/ApiExceptionHandler.java` (moved by review R26 to remove package cycles)
- *(step 4)* `service/TmdbClient.java`, `TmdbMapper.java`, `controller/TmdbController.java`
- *(step 5)* `service/WatchEventService.java`, `WatchthroughService.java`
- *(step 6)* `controller/dto/search/` (`FilterNode`), `repository/spec/SpecificationBuilder.java`, `service/SearchService.java`, `controller/SearchController.java`
- *(step 7)* `service/TaskService.java` (missing-field query), `controller/TaskController.java`
- *(step 8)* `controller/ExportController.java`, `service/ImportService.java`
- *(step 9)* `controller/SavedSearchController.java`, `service/SavedSearchService.java`, `repository/SavedSearchRepository.java`, `db/migration/V4__saved_search.sql`
- Frontend: `models/` (entry, field, label), `services/` (auth, entry, field, label, trash), `utils/field-format.ts`, `utils/field-values.ts`, `components/value-or-unknown/`, `entry-form/`, `label-chips/`, `pages/list|detail|add|trash|login|search|tasks/`, `guards/`, `interceptors/`, `testing/`; later the add stepper in `pages/add/` *(step 4)*, `components/query-group/` and `query-condition/`, `services/search.service.ts`, `utils/search-query.ts` *(step 6)*, watch components *(step 5)*; *(step 12)* the full-mode files `components/item-badge|entry-options|list-options/*.full.*`, `utils/entry-options.full.ts` with their normal stand-ins, `services/page-load.service.ts`, `scripts/check-build.mjs`; backend `config/WebConfig.java`, `security/CurrentSession.java`, `FullAccessOnly.java`, `FullAccessHandlerMapping.java`, `controller/FullAccessLabelController.java`
- *(step 13)* backend `db/migration/V5__cast.sql`; `model/entity/Person.java`, `CastRole.java`; `model/tmdb/TmdbCredits.java`, `TmdbAggregateCredits.java` (TMDB's records), `model/TmdbValues.java` (+ `cast`, with the records `CastMember`, `Role`, `CastRef`), `model/CastPick.java`, `ResolvedRole.java`, `NewRole.java`, `RoleChange.java`, `PersonEntries.java`, `ExportedData.java`, `ImportFile.java`, `ImportedPerson.java`, `model/field/FieldKind.java` (+ `SEARCH`); `repository/PersonRepository.java`, `CastRoleRepository.java`, `repository/spec/VisibilitySpecs.java` (+ `personVisibleTo`, `personHiddenFrom`, `castVisibleTo`, `linkedPersonVisibleTo`), `CastSpecs.java`, `EntrySpecs.hasActor`; `service/CastService.java`, `PersonService.java`, `TmdbTitles.java`, `PictureUrls.java`, changes in `TmdbClient`, `TmdbMapper`, `TmdbService`, `LabelService`, `EntryService`, `ExportService`, `ImportService`, `FieldMetadataService`; `controller/CastController.java`, `PersonController.java`, `FullAccessPersonController.java`, `controller/dto/cast/` (`CastPickRequest`, `CastRoleResponse`, `PersonView` / `PersonResponse` / `FullPersonResponse`, `CastRoleUpdateRequest`, `PictureRequest`, `PersonUpdateRequest`, `NewRoleRequest`, `PersonEntriesResponse`), `controller/dto/tmdb/TmdbCastMemberDto.java`, `TmdbRoleDto.java`, `controller/dto/export/` (+ `ExportPersonView`, `ExportPerson`, `FullExportPerson`, `ExportRole`, `ImportPerson`, `ImportRole`), `controller/mapper/CastMapper.java`; test fixtures in `src/test/resources/wiremock/tmdb/` (re-recorded details with credits, plus the new recordings). Frontend `models/cast.model.ts`, `services/cast.service.ts`, `person.service.ts`, `components/cast-picker/`, `cast-list/`, `cast-add/`, `person-picture/`, `utils/picture-url.ts`, `utils/cast.ts`, `utils/label-suggestions.ts` (+ `latestSuggestions`); the full-build slot `components/person-options/` (`.full` + stand-in) and `services/person-options.service.ts` (`.full` + stand-in); `pages/person/` (D1)

## Verification
- **Backend:** Testcontainers (real Postgres) integration tests for
  - search: nested AND/OR, every operator including IS_UNKNOWN / IS_MISSING, rejecting unknown fields and too-deep trees, excluding trash
  - hidden mode:
    - every endpoint in normal mode returns zero hidden entries, hidden genres or hidden tags, and no `hidden` property; this includes tasks, trash, export and counts
    - a normal-mode tag edit keeps hidden tag links; a search on a hidden tag in normal mode returns nothing
    - both logins have similar timing (`LoginTest`, retried against noise; the structural guarantee is `AuthServiceUnitTest.everyLoginChecksBothHashes`)
    - a normal-mode create, update or import that sends `hidden=true` leaves the column false
  - sessions: a session older than 8 hours is rejected; logout invalidates it
  - config: startup fails with missing or identical password hashes; a password that matches both hashes gets the wrong password's response and one server-log error (`AmbiguousPasswordLoginTest`, `AuthServiceUnitTest`); `hash-password` refuses the same password for both (`HashPasswordCommandTest`)
  - tasks: adding a field gives every existing entry it applies to an open task; fields from two migrations appear in one task; answering some fields shrinks the task; a field that doesn't apply to the entry's type (or has `needs_input = false`) never creates a task
  - field states: setting a value removes the unknown marker; marking unknown nulls the value; clearing makes it MISSING; deleting an entry deletes its markers; the startup check fails on a mismatch between code and `field_definition`
  - watch tracking: a watch event or watchthrough sets the status to WATCHED (from WANT_TO_WATCH or null); an entry with a null status and no marker shows up as a task; progress beyond a season's episode count is rejected
  - trash: deleted entries vanish everywhere, restore brings them back, permanent delete cascades
  - TMDB mapping, using WireMock with recorded responses (movie and series with seasons); the preview endpoint saves nothing; the diff only lists differing fields
  - adult titles (fixtures derived from the recordings, never recorded): normal-mode search never sends `include_adult=true` nor returns an adult title, full mode does; a normal-mode preview, diff or genre link of an adult id equals the nonexistent-id answer; full mode pre-ticks `hidden`; the caches stay per mode
  - duplicate check: "lord of the ring" finds "The Lord of the Rings"; a hidden entry is never returned in normal mode; creating a second entry with the same TMDB id succeeds
  - export and import round trip: export, wipe, import → same data
  - actors (step 13): the credits mapping on recorded responses (an actor with two roles in one movie, a split "A / B" character, voice roles of an animated movie and an animated series with episode counts, the first 20 by billing order); `addCast` resolves keys against TMDB, rejects foreign keys, skips duplicates and writes nothing on any error; nothing is attached without being sent; role edit and remove; the picture URL rule (http/https, length, user info) in the service, Bean Validation and the CHECK; a permanent delete removes the roles and keeps the actors; normal mode with a hidden actor and an actor only hidden or trashed entries use seeded: neither appears in any entry's cast, the preview, the diff, the export or (D1/D2) person pages, suggestions and search, and each person endpoint answers their ids like an unknown id; `PATCH /api/people/{id}` like an unknown path; residual risks 4 and 7 documented by tests; the export / import round trip keeps actors and roles
- **Frontend:** component tests for the query builder (the tree it produces → JSON), the "value or unknown" input, and the dynamic form. Every spec runs against both builds (`ng test`, `ng test --configuration full`), and the build check proves the normal production build free of full-mode markers, full-build file names and source maps (step 12).
- **End-to-end by hand:** `docker compose up -d db` (not plain `up -d`: since 9.4 that also starts the `app` container on port 8080, which clashes with the backend started next and runs the migrations), start the backend and `ng serve`, then:
  - log in with password A, add a movie (Watched) and a series (Want to watch) through the TMDB preview, log a watch, start a watchthrough and check the series switches to Watched with progress "S1E3 of 10"
  - log in with password B, mark one entry hidden and check the icon
  - log back in with A and confirm the entry is gone from lists, search, tasks, tags, trash, export and counts, and that the browser's devtools (cookie, responses) show no trace of it
  - add the `rating` migration, restart, and confirm tasks appear for every existing entry; mark one rating unknown and fill another, and confirm both tasks disappear
  - `docker compose down`, then `up` again → all data still there
