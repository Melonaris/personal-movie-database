# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** Step 4, sub-task 4.7 (follow-up), then Step 5, sub-task 5.1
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
- [x] 3.7 Frontend: login, list, detail, edit form, icon, trash
- [x] 3.8 Tests (whole leak checklist)
- [x] Step 3 done criteria verified

### Step 3R: Refactor to a layered architecture (opus, high)
- [x] 3R.1 docs/architecture.md
- [x] 3R.2 model/: entities, enums, field domain types
- [x] 3R.3 repository/: Spring Data repositories + Specifications, remove VisibilityJpaDialect
- [x] 3R.4 service/: FieldMetadataService, FieldStateService, entry/label/trash/auth services
- [x] 3R.5 controller/: dto, mapper, thin controllers; exception/; security/
- [x] 3R.6 ArchUnit layer test
- [x] 3R.7 Frontend by-type layout
- [x] 3R.8 Full test run + manual smoke check
- [x] 3R.9 Docs: plan.md, CLAUDE.md, build-steps.md
- [x] Step 3R done criteria verified

### Step 4: TMDB and add flow (opus, high)
- [x] 4.1 TmdbClient + TmdbMapper
- [x] 4.2 similar / search / preview endpoints
- [x] 4.3 tmdb-diff + take over values
- [x] 4.4 Frontend add stepper
- [x] 4.5 Frontend comparison screen
- [x] 4.6 Tests
- [~] 4.7 Follow-up (user request): recorded TMDB fixtures (Bearer), opt-in live tests + re-record behind TMDB_LIVE_TEST, genre linking by TMDB genre id per plan.md, docs
- [ ] Step 4 done criteria verified (WireMock end to end done; user's manual check against real TMDB passed 2026-11-17; re-tick after 4.7)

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

### Session 6: Step 4.7 follow-up (opus), in progress
- Done so far (`step 4.7 (part)` commits): recorded TMDB fixtures (bearer-only client, stubs match `Authorization: Bearer .+`), `FixtureSecretsTest`, opt-in `TmdbLiveTest` + `TmdbFixtureRecorder` behind `TMDB_LIVE_TEST=true`.
- **Docker Desktop is down** (it crashed at start on a stale socket file in `%LOCALAPPDATA%\Docker\run`, error dialog "Quit / Reset to factory defaults"; never reset, it would delete the `pmdb-pgdata` volume). Until it runs again, only the tests without Testcontainers could run (ArchitectureTest, FixtureSecretsTest, TmdbClientTest, TmdbMapperTest green; TmdbLiveTest green against the real TMDB). TmdbApiTest / TmdbDiffTest were updated to the recorded values but **not run yet**.
- Left: genre linking by `tmdb_genre_id`, the manual check against the real TMDB, docs, ticking 4.7.

### Session 5: Step 4 TMDB and add flow (opus)
- All of 4.1 to 4.6 done and committed; done criteria verified. Backend **185** tests green (was 144), frontend **102** green (was 71). One full backend run had `LoginTest.bothLoginsHaveSimilarTiming` fail once (ratio 1.84 > 1.5 under load, unrelated to step 4); it passed on the rerun and in the final full run.
- **No TMDB API key was available**, so the real TMDB API was never called. The WireMock fixtures in `backend/src/test/resources/wiremock/tmdb/` (`mappings/` + `__files/`) are **hand-written, not recorded**, following TMDB v3's documented shapes: `/search/movie` (Heat, The Lord of the Rings), `/search/tv` (Breaking Bad, The Last of Us), `/movie/949`, `/movie/120`, `/movie/550000` (empty values), `/tv/1396` (Ended, specials season 0, 5 seasons, 62 episodes), `/tv/100088` (Returning Series, an announced season without episodes), 404 and 401 bodies. **Re-record them once a key exists** (and strip the key from recorded URLs).
- **End to end against WireMock** (`./mvnw spring-boot:test-run`, which now also starts the WireMock fixtures via `TmdbWireMockConfiguration`, plus `ng serve`, built-in browser, normal-mode login with the test password): added Heat (Watched) and Breaking Bad (Want to watch) through title check → TMDB search → TMDB id check → preview → save; the status row blocked saving until chosen; the live card showed the entry; Breaking Bad got 5 seasons / 62 episodes and "Ended". Adding "heat" again showed the title warning, then the stronger TMDB-id warning, "Add it anyway" reached the preview, "Skip TMDB" opened the manual form with the title filled in. The comparison screen for Breaking Bad (after setting 2 seasons, Returning and an unknown description by PATCH) listed exactly description, airing status and seasons, nothing ticked; taking description and seasons over saved 5 seasons and kept "Returning". curl: a hidden "The Lord of the Rings" (tmdbId 120) made in full mode was `[]` in normal mode's `/api/entries/similar` (title and TMDB id), shown with `hidden: true` in full mode, and its `tmdb-diff` was a 404 in normal mode. Servers stopped afterwards; the dev DB was not used. **Still open: the same check against the live TMDB once the user adds `TMDB_API_KEY` to `backend/.env`.**
- Hidden-mode browser clicks: the browser pane was hidden (268 px viewport), so buttons were clicked with small page scripts and inputs filled with `form_input`.
- **API added:**
  - `GET /api/entries/similar?title=&type=&tmdbId=` → `[{id, type, title, originalTitle, year, sameTmdbId}]` (+ `hidden` in full mode, separate DTO). Same TMDB id (needs `type`; TV and movie ids are separate namespaces) first, then pg_trgm title matches (`%` operator, i.e. `pg_trgm.similarity_threshold` 0.3, on title or original title, best score first, max 10). Trash and, in normal mode, hidden entries are never considered (native `@Query` behind `EntryRepository.findSimilarTitles(ctx, ...)`, `findAllLive(ctx, ...)`). 400 without title and tmdbId, or tmdbId without type.
  - `GET /api/tmdb/search?query=&type=` → `[{tmdbId, type, title, originalTitle, releaseDate, year, overview, posterPath}]` (first TMDB page).
  - `GET /api/tmdb/preview?tmdbId=&type=` → `TmdbValuesResponse` with the entry's property names (`genres` as names, `seasons`, `seasonCount`, `totalEpisodes`), absent = TMDB doesn't provide it. Saves nothing (test checks every table's row count).
  - `GET /api/entries/{id}/tmdb-diff` → `{entryId, tmdbId, differing: [keys], current, tmdb}`; only differing fields are listed and filled on both sides (keys are field keys plus `seasons`). 400 `tmdbId` when the entry has none or TMDB doesn't know it; a hidden entry in normal mode is a bare 404.
  - `EntryRequest.seasons` (`[{seasonNumber, episodeCount}]`, series only) for create and for taking TMDB's seasons over via `PATCH /api/entries/{id}`; it replaces all seasons (`SeriesSeasonRepository.replace(ctx, ...)`). 400 `seasons` for a movie, a season number listed twice, or negative counts.
  - Errors: a missing required parameter is now 400 `{"errors": {param: "is required"}}`; TMDB unavailable is 503 `{"errors": {"tmdb": message}}`.
- **Without a key** (closest reading; plan.md doesn't say): the app starts normally; TMDB search, preview and diff answer 503 `{"errors": {"tmdb": "TMDB is not configured (no API key). Add the entry by hand."}}` without any outgoing request; the stepper shows the message with "Add by hand" / "Try again", and the manual path works as before. `TmdbNotConfiguredTest` covers it. The test `application.properties` sets an empty key and an unreachable base URL, so no test can reach the real TMDB even if `backend/.env` gets a key.
- **Decisions not in plan.md (closest readings, please review):**
  1. `app.tmdb.api-key` takes a v3 API key (sent as `api_key` query parameter) or a v4 read access token (starts with `eyJ`, sent as `Authorization: Bearer`). `TmdbClient` never logs the key or a URL: on errors it logs the status code or the exception class only (an I/O error message would contain the URL and with it a v3 key); `TmdbProperties.toString()` redacts the key. New optional `TMDB_BASE_URL` (default `https://api.themoviedb.org/3`), used for the WireMock runs; not in `.env.example` because an empty value would override the default.
  2. Caching: Caffeine via `spring.cache` (`maximumSize=500, expireAfterWrite=1h`), caches `tmdb-search` (type + query), `tmdb-movie`, `tmdb-series`; errors are not cached. New dependencies: `spring-boot-starter-restclient`, `spring-boot-starter-cache`, `caffeine` (Boot-managed 3.2.4), test `org.wiremock:wiremock-standalone` 3.13.2 (shaded).
  3. Mapping: TMDB's `""` / `0` / null become "not provided"; seasons leave out season 0 ("Specials") and seasons with 0 episodes (announced but not aired), so `seasonCount` is the number of real seasons. Airing status: Returning Series → RETURNING, Ended → ENDED, Canceled/Cancelled → CANCELED, In Production / Planned / Pilot → IN_PRODUCTION, anything else → not provided. TMDB response types are records in `model/tmdb/` (service-internal), the mapped values `model/TmdbValues`.
  4. **Hidden genres and TMDB:** in normal mode the preview and the diff leave out a TMDB genre whose local genre (matched by `tmdb_genre_id`) is hidden (`GenreRepository.tmdbGenreIdsHiddenFrom(ctx, ...)`). Genres are still written by name through the existing `LabelService` rules, so genres created from TMDB keep `tmdb_genre_id = null`. **Deviation:** plan.md says "TMDB import: a hidden genre is still linked"; in normal mode the hidden genre is not linked on a new entry (the client never sees it, and creating a visible genre with the same `tmdb_genre_id` would hit the unique constraint and leak). Full mode sees and links it by name. Existing hidden links are kept on normal-mode edits as before. Filling `tmdb_genre_id` safely (and linking hidden TMDB genres server-side on create) would need a design decision.
  5. Diff: a field is listed only when TMDB has a value and it differs (TMDB "not provided" is never offered, since taking it would only clear your value); an UNKNOWN or MISSING current value with a TMDB value is listed. Genres compare as case-insensitive name sets (only the genres the session sees on both sides), seasons as the whole sorted list. `title` and `posterPath` are compared too. A TMDB id TMDB doesn't know is a 400 on the diff (the entry itself exists), but a bare 404 on the preview.
  6. Duplicate check: one endpoint for both checks (title and TMDB id), the TMDB id match is marked `sameTmdbId` and listed first. `type` filters both. Errors of the check are ignored by the stepper (it is only a warning).
  7. Frontend: the stepper is a page-level step signal (title → TMDB → check → preview, plus `manual`), not `mat-stepper`. Preview rows: "Take from TMDB" ticked by default where TMDB has a value; unticking shows the field's own input (value or unknown, chips for genres) prefilled with TMDB's value; status, tags and fields TMDB lacks are always inputs; seasons are one row; the hide toggle exists only in full mode. The comparison screen is a new route `entries/:id/refresh` (`pages/refresh/`), linked from the detail page when the entry has a TMDB id ("Refresh from TMDB" for tasks comes with step 7). TMDB attribution ("This product uses the TMDB API but is not endorsed or certified by TMDB.", link to themoviedb.org) on the TMDB steps and the comparison screen; posters load from `https://image.tmdb.org/t/p/`.
- **Normal-mode tests with hidden data seeded for the new endpoints:** `HiddenModeLeakTest.theDuplicateCheckOnlySeesVisibleEntries` (new) and the generic GET test (now asserts it covers `/api/entries/similar`, `/api/tmdb/search`, `/api/tmdb/preview`, `/api/entries/{id}/tmdb-diff`; hidden ids give 404 on the diff); `DuplicateCheckTest.aHiddenEntryIsNeverFoundInNormalModeButIsInFullMode`; `TmdbApiTest.inNormalModeThePreviewLeavesOutHiddenGenres`, `.inNormalModeNoTmdbEndpointRevealsHiddenEntries`; `TmdbDiffTest.inNormalModeTheDiffRevealsNothingHidden`; frontend `similar-entries`, `tmdb-preview`, `add.page`, `refresh.page` specs (no hide toggle / icon / "hidden" text in normal mode). There are no new POST endpoints (seasons ride on the existing create/PATCH).
- Other tests: `TmdbClientTest` (parsing, 404, no key sends nothing, rejected key, unreachable, bearer token; key never in the log), `TmdbMapperTest`, `TmdbApiTest` (search, preview, saves nothing, cache, add a movie and a series from their preview), `TmdbDiffTest` (only differing fields, seasons take-over, unknown marker removed, saves nothing, validation), `DuplicateCheckTest` ("lord of the ring" finds "The Lord of the Rings", original title, type, trash, same TMDB id, duplicates can be created).
- Left open: the live TMDB check (needs a key) and re-recording the fixtures; the genre-linking question in decision 4.

### Session 4: Step 3R Refactor to a layered architecture (opus)
- All of 3R.1 to 3R.9 done and committed (the session was interrupted once by the usage limit after `8d576f2`; nothing was lost, it continued from the working tree). Done criteria verified: backend **144** tests green (was 123), frontend **71** green (was 59), `ArchitectureTest` green, every leak-checklist test still exists (map below). `docs/architecture.md` describes the code as it is. No migration was touched; the dev DB was not used.
- Smoke check (3R.8) in the built-in browser against a throwaway Testcontainers DB (`./mvnw spring-boot:test-run` + `ng serve`, test passwords): full login → add Heat with unknown fields → edit title and TMDB id → hide it (icon) → move to trash (trash shows it with icon) → normal login: empty list, no "Only hidden", empty trash, detail URL "Not found" → full login → restore → it is back in the library with the icon. After the restore, curl in normal mode: empty list, 404 for the id, `/api/fields` without `hidden`. Servers stopped afterwards. Note: the browser pane was hidden, so coordinate clicks were unreliable; inputs were filled with `form_input` on accessibility refs.
- **What moved where (backend, `com.pmdb`):**
  - `entry/Entry`, `SeriesSeason`, `tags/Tag`, `Genre`, `watch/WatchEvent`, `Watchthrough`, `auth/AuthSession`, `fields/FieldDefinition` → `model/entity/` (Tag and Genre implement the new `Label` interface); enums → `model/enums/` (plus `EntryListFilter`, `EntrySort` from `EntryListQuery`, and `LabelKind`); `fields/AppliesTo`, `EntryField`, `FieldState`, `FieldType`, `Operator` → `model/field/`; `fields/RegisteredField` → `model/field/FieldMetadata` (no `java.lang.reflect.Field` any more) + `FieldKind`; new model records `EntryInput`, `EntryWithStates`, `ComputedValues`, `LoginResult`; `EntryListQuery` → `model/`.
  - `entry/EntryRepository` (JPQL strings) and `tags/LabelRepository` → Spring Data `repository/EntryRepository`, `TagRepository`, `GenreRepository` with `SessionContext` default methods; new `WatchEventRepository`, `WatchthroughRepository`, `SeriesSeasonRepository` (the computed-value queries of `ComputedFields`, now joined to the entry and filtered on hidden); `AuthSessionRepository`, `FieldDefinitionRepository` → `repository/`; `repository/spec/VisibilitySpecs`, `EntrySpecs`, `LabelSpecs`.
  - `fields/FieldRegistry` → `service/FieldMetadataService`; `fields/FieldStateService` → `service/FieldStateService` (typed accessor table instead of reflection writes); `entry/EntryService` → `service/EntryService` + `service/TrashService`; `entry/EntryLabels` → `service/LabelService.apply` (with `tags/LabelService`); `entry/ComputedFields` → `service/ComputedValuesService`; `auth/LoginService` → `service/AuthService` (now also does the rate limiting and replacing the previous session).
  - `entry/EntryController`, `TrashController`, `tags/LabelController`, `fields/FieldController`, `auth/LoginController` → `controller/EntryController`, `TrashController`, `LabelController`, `FieldController`, `AuthController`; `entry/EntryDtos`, `fields/FieldDto`, `LoginRequest` → `controller/dto/entry|label|field|auth/` + `PageResponse`; `entry/EntryMapper` → MapStruct `controller/mapper/EntryMapper`, `LabelMapper`, `FieldMapper` (+ `HiddenFlag`); `entry/EntryRequestReader` and `fields/FieldValue` removed.
  - `auth/SessionContext`, resolver, `SessionAuthFilter`, `SessionAuthentication`, `SessionCookie`, `SessionTokens`, `LoginRateLimiter`, `SessionCleanupJob`, `HashPasswordCommand`, `config/PasswordHashStartupCheck` → `security/`; `api/ApiExceptionHandler`, `NotFoundException`, `fields/FieldValidationException`, `FieldMappingException` → `exception/` (+ `ErrorResponse`). Removed: `auth/VisibilityJpaDialect`, the `@FilterDef`/`@Filter` on `Entry`, `SessionContext.current()` / `currentIsRestricted()`, the dialect installer in `WebConfig`.
  - New build dependencies: MapStruct 1.6.3 (processor with `unmappedTargetPolicy=ERROR`), ArchUnit 1.4.1 (test).
- **What moved where (frontend, `src/app/`):** `auth/auth.service` → `services/`, `auth.guard` → `guards/`, `auth.interceptor` → `interceptors/`; `entries/entry.service` → `services/entry.service` (entries only) + new `services/trash.service`, `services/label.service`; `fields/field.service` → `services/`; `entries/entry.model`, `fields/field.model` → `models/` (+ `models/label.model`; logic moved out); `fields/field-format` → `utils/`; new `utils/field-values` (API shape ↔ form values, `errorsOf`, `hasHiddenProperty`, `known`/`UNKNOWN`/`MISSING`); `entries/entry-form`, `label-chips`, `hidden-icon`, `fields/value-or-unknown` → `components/<name>/`; `pages/*.page.ts` → `pages/<name>/`; `fields/test-fields`, `entries/test-entries` → `testing/`. Every page and component has `.ts`, `.html`, `.scss`, `.spec.ts` (new specs: add, search, tasks pages, hidden-icon, field-values). Components no longer inject services: the entry form takes the field list as an input, the label chips emit `search` and get `suggestions`; the add and detail pages call `LabelService`.
- **PATCH choice:** `EntryRequest` is a small class whose setters record the field key of every property Jackson sets (`getPresentFields()`); the mapper passes it on as `EntryInput.present()`. Absent = unchanged, `null` = clear (MISSING), key in `unknownFields` = UNKNOWN. No extra dependency (JsonNullable has no settled Jackson 3 version), plain JSON for the client.
- **Leak checklist → tests after the refactor** (renames only; none weakened or removed):
  - `hidden` left out of DTOs: `controller/EntryDtoTest` (was `entry/EntryDtoTest`; now checks `EntryResponse`/`LabelResponse` vs. the full ones, and that the normal mapping drops `hidden`), `HiddenModeLeakTest.everyGetEndpoint…` / `.writeResponses…`, `controller/FieldControllerTest`
  - toggle, filter, icon not rendered: frontend `pages/list/list.page.spec`, `pages/detail/detail.page.spec`, `components/entry-form/entry-form.component.spec`, `pages/trash/trash.page.spec`, `components/label-chips/label-chips.component.spec` (+ new `pages/add/add.page.spec`, `components/hidden-icon/hidden-icon.component.spec`); backend `HiddenModeLeakTest.theHiddenListFilterIsIgnoredInNormalMode`
  - 404 never 403: `HiddenModeLeakTest.everyOperationOnAHiddenEntryIsA404…`, `controller/EntryControllerTest.aHiddenEntryIsA404…`, `controller/LabelTest.aHiddenLabelIsA404…`
  - totals and pagination: `HiddenModeLeakTest.totalsAndPages…`, `controller/EntryControllerTest.listFiltersAndCounts…`
  - autocomplete: `controller/LabelTest.autocompleteOffers…`, `HiddenModeLeakTest.autocomplete…`, new `repository/VisibilitySpecsTest.labelsAreVisibleOnlyIf…`
  - hidden labels never appear, same-name tag succeeds: `controller/LabelTest` (several), `HiddenModeLeakTest.hiddenLabelsNeverAppear…`
  - duplicate of a hidden entry: `HiddenModeLeakTest.creatingADuplicateOfAHiddenEntrySucceedsNormally`
  - trash: `controller/TrashTest.hiddenEntriesInTheTrash…`, `HiddenModeLeakTest.theTrash…`
  - `/api/fields`: `controller/FieldControllerTest`, `HiddenModeLeakTest.fieldsLeaveOut…`
  - other renames: `entry/EntryControllerTest`, `TrashTest`, `tags/LabelTest`, `entry/EntryApi`, `TestData` → `controller/`; `auth/LoginTest` → `controller/LoginTest`; `auth/LoginServiceUnitTest` → `service/AuthServiceUnitTest`; `auth/SessionAuthFilterTest`, `HashPasswordCommandTest`, `AuthTestSupport`, `config/PasswordHashStartupCheckTest` → `security/`; `fields/FieldRegistryTest` → `service/FieldMetadataServiceTest`; `fields/FieldRegistryStartupTest` → `service/FieldMetadataStartupTest`; `fields/FieldStateServiceTest` → `service/FieldStateServiceTest` (rewritten for typed inputs).
  - `entry/VisibilityFilterTest` tested the removed Hibernate filter; replaced by `repository/VisibilitySpecsTest` (entries, trash, deletes, labels, watch data, specs compose, a null context is an error). Its "normal-mode persist is always visible" case is now `service/EntryServiceTest`. Its "a FULL context in a normal request still can't reveal it" case no longer applies: the passed `SessionContext` is now the only authority.
  - `EntryControllerTest.normalModeHiddenInsideFieldsIsRejected…` → `normalModeHiddenAsAFieldKeyIsRejectedExactlyLikeANonexistentField` (field keys are only named in `unknownFields` now); `createRejectsFieldsOfTheOtherTypeAndInvalidValues` checks the bounds together (Bean Validation) and the unreadable date separately (Jackson stops at the first unreadable value).
  - New: `HiddenModeLeakTest.anyHiddenValueInNormalModeRequestsIsIgnoredLikeAnUnknownProperty`, `EntryControllerTest.normalModeIgnoresAnyHiddenValue…`, `.releaseDateSortPutsEntriesWithoutADateLast`, `EntryDtoTest.presentNullAndAbsentAreDifferent`, `FieldStateServiceTest.everyColumnAndComputedFieldNeedsAnAccessor` and others, `ArchitectureTest` (7, including a check that its custom rules catch a deliberately bad class), `EntryRequestValidationTest`.
- **Deviations from plan.md / closest readings (please review):**
  1. **API shape changed** as build-steps 3R asks: typed request and response properties plus `fieldStates`, instead of `{fields: {key: {state, value}}}`. plan.md Feature 1 ("API shape") updated. Response values of empty fields are left out (`NON_NULL`); `fieldStates` covers every applicable field including computed ones, and in full mode `hidden`.
  2. **One request DTO for both modes** (`EntryRequest` with `hidden`), as build-steps 3R specifies, instead of plan.md's "separate request DTOs". To keep the guarantee, `hidden` (also in `LabelUpdateRequest`) is a raw `Object` that only full mode interprets: a typed `Boolean` would have made `"hidden":"x"` a 400 in normal mode and revealed the property. Responses stay separate types. plan.md Feature 3 updated.
  3. Hidden filtering is Specifications only; the Hibernate filter safety net is gone (as asked). ArchUnit forbids calling the entry, label and watch-data repositories outside `repository/` through any method without a `SessionContext` (except `save` / `saveAndFlush` / `flush`).
  4. Error format (`ApiExceptionHandler`): 400 `{"errors": {fieldKey: message}}` now also for Bean Validation, unreadable JSON / wrong value types (keyed by field, e.g. `releaseDate`, `type`; `tags`/`genres` reported as `tag`/`genre`) and bad parameters (keyed by parameter name; before, Spring's default error body). 404, 401, 429 stay bare. Labels in messages come from the normal-mode metadata. A wrong value type is reported one at a time (Jackson stops at the first), bounds all at once.
  5. Request bounds: `@Min(1)` on `tmdbId` and `runtimeMinutes` duplicate the `@EntryField` min; `EntryRequestValidationTest` keeps them equal, and the service checks the metadata bounds again.
  6. New create/update rules made explicit by typed requests: a value plus the same key in `unknownFields` is a 400; `hidden` in `unknownFields` is "unknown field" in normal mode and "Hidden is required" in full mode; a present `null` for a field of the other type is "does not apply" (as before for MISSING). `hidden: null` in full mode means "leave as is".
  7. `PATCH /api/tags|genres/{id}` in normal mode still returns the label unchanged (service ignores `hidden`); in full mode a non-boolean `hidden` is now a 400.
  8. Frontend: `app.config.ts` still calls `provideHttpClient` (configuration, not a use of `HttpClient`). The form keeps its `{state, value}` model internally; `utils/field-values.ts` converts.
- Left open: nothing from 3R. Step 4 should put TMDB code in `service/` + `controller/dto/tmdb/` and its duplicate-check query in `EntryRepository` behind a `SessionContext` method (see the updated build-steps).

### Session 3: Step 3 Auth, hidden mode, entry CRUD, trash (opus instead of fable)
- All of 3.1 to 3.8 done and committed; done criteria verified: every leak-checklist item has a passing test (map below). Backend 123 tests green (`./mvnw test`), frontend 59 green (`npm test -- --watch=false`). Manual check in the browser against a throwaway Testcontainers DB (`./mvnw spring-boot:test-run`, which uses the test hashes): full login → add movie → hide it (icon shows) → logout → normal login: list empty, no "Only hidden" toggle, the detail URL shows "Not found" (404). The dev DB was not touched.
- **Test passwords:** `src/test/resources/application.properties` now holds hashes of the dummy passwords `normal-test-password` / `full-test-password` (see `AuthTestSupport`); the passwords of the old test hashes were unknown.
- **Leak checklist → tests:**
  - `hidden` left out of DTOs: `EntryDtoTest`, `HiddenModeLeakTest.everyGetEndpoint…` / `.writeResponses…`, `FieldControllerTest`
  - toggle, filter, icon not rendered: frontend `list.page.spec`, `detail.page.spec`, `entry-form.component.spec`, `trash.page.spec`, `label-chips.component.spec`; backend `HiddenModeLeakTest.theHiddenListFilterIsIgnoredInNormalMode`
  - 404 never 403: `HiddenModeLeakTest.everyOperationOnAHiddenEntryIsA404…`, `EntryControllerTest.aHiddenEntryIsA404…`, `LabelTest.aHiddenLabelIsA404…`
  - totals and pagination: `HiddenModeLeakTest.totalsAndPages…`, `EntryControllerTest.listFiltersAndCounts…`
  - autocomplete: `LabelTest.autocompleteOffers…`, `HiddenModeLeakTest.autocomplete…`
  - hidden labels never appear, same-name tag succeeds: `LabelTest` (several), `HiddenModeLeakTest.hiddenLabelsNeverAppear…` (search: step 6 and TMDB preview: step 4 must add their own)
  - duplicate of a hidden entry: `HiddenModeLeakTest.creatingADuplicateOfAHiddenEntrySucceedsNormally` (the duplicate-check endpoint itself is step 4)
  - trash: `TrashTest.hiddenEntriesInTheTrash…`, `HiddenModeLeakTest.theTrash…` (export: step 8)
  - `/api/fields`: `FieldControllerTest`, `HiddenModeLeakTest.fieldsLeaveOut…`
  - `HiddenModeLeakTest.everyGetEndpointInNormalModeReturnsNoTraceOfHiddenData` discovers **every** GET `/api/**` mapping, so new GET endpoints are checked automatically (fails on the hidden marker or the word "hidden" in any body). A deliberate leak in `LabelRepository` made 3 of its tests fail (checked, then reverted).
  - also: session expiry and logout (`SessionAuthFilterTest`, `LoginTest`), timing (`LoginTest.bothLoginsHaveSimilarTiming`, `LoginServiceUnitTest.everyLoginChecksBothHashes`), trash (`TrashTest`)
- Decisions not in plan.md (closest readings, please review):
  1. **The Hibernate filter is switched per transaction, not by a HandlerInterceptor.** open-in-view is off, so there is no request-wide EntityManager an interceptor could enable the filter on. `VisibilityJpaDialect` (installed on the EMF by `WebConfig`) enables or disables `visibleOnly` at every transaction begin from the request's `SessionContext`. The filter is `autoEnabled` (fail closed: no session means normal mode) and `applyToLoadByKey` (covers `em.find`). There is no class named `VisibilityFilterInterceptor`. Consequence for tests: MockMvc tests must **not** be `@Transactional` (the outer test transaction would fix the filter state); they clean up with `TestData.wipe`.
  2. Repository layer: `EntryRepository` (entries, lists, counts, trash) and `LabelRepository` (tags, genres). Every method takes `SessionContext` and adds explicit `hidden` conditions (`EntryRepository.visibleOnly(ctx, alias)`). Steps 4 to 8 should put their queries there too (watch data, tasks, similar, export), joined to entry and filtered on hidden.
  3. Auth API: `POST /api/auth/login {password}` → 204 + cookie `pmdb_session` (HttpOnly, Secure, SameSite=Strict, Path=/, no Max-Age); 401 / 429 with empty bodies. `POST /api/auth/logout`, `GET /api/auth/session` (204 / 401). A new login deletes the browser's previous session. Rate limit: 5 failed logins per client address per minute (`app.auth.login-max-failures`, `app.auth.login-failure-window`); a success clears them. Cleanup job hourly (`app.auth.session-cleanup-interval`). Spring Security: stateless, no form or basic login, CSRF off (SameSite=Strict cookie plus JSON API), `UserDetailsServiceAutoConfiguration` excluded, ERROR dispatches permitted. Startup now also *warns* (does not refuse) when the two hashes have different BCrypt costs, since that would make the two logins take different times.
  4. Entry API: `GET /api/entries?filter=ALL|WATCHLIST|WATCHED|STATUS_NEEDS_INPUT&type=&sort=TITLE|CREATED|UPDATED|RELEASE_DATE&page=&size=` → `{items,total,page,size}` (size at most 200); full mode only: `&hidden=true|false`, read as a raw string and ignored in normal mode, so even an invalid value makes no difference. `GET` / `PATCH` / `DELETE /api/entries/{id}`, `POST /api/entries`, body `{fields:{key:{state,value}}, hidden?}`. Edits use `PATCH /api/entries/{id}`; plan.md's `PATCH /api/entries/{id}/fields` (task completion, step 7) can be an alias of it. Create: `type` and `title` required, and every applicable needs-input field must be KNOWN or UNKNOWN (the 400 lists them). Errors: 400 `{errors:{key:msg}}`; bare 404 (also for trashed entries on the normal endpoints).
  5. Response DTOs (`EntryDtos`): `NormalEntry` / `FullEntry` (adds `hidden`; labels as `{id,name,hidden}`). The `fields` map includes the computed fields (`ComputedFields`: lastWatched = latest watch_event; seasonCount / totalEpisodes from series_season; watchthroughStatus = the IN_PROGRESS one, else the most recently created; MISSING without data). In full mode `fields.hidden` is present and writable too; normal mode rejects `fields.hidden` exactly like a nonexistent key. Request bodies are read per mode (`EntryRequestReader`); the normal DTO has no `hidden`.
  6. Tags and genres (`EntryLabels`) are written as name lists (`fields.tag` / `fields.genre`: KNOWN list or MISSING; UNKNOWN rejected). Normal mode keeps hidden links, links the visible label of that name or creates a new visible one. Full mode keeps the entry's existing label of that name, else takes the visible one, else the hidden one, else creates a visible one. Genres can be typed by hand (created with `tmdb_genre_id` null). `GET /api/tags?q=&limit=` and `GET /api/genres?q=`: normal = not hidden and used by at least one visible, non-deleted entry; full = all labels. `PATCH /api/tags/{id}` and `/api/genres/{id}` with `{hidden}` (full only; normal mode reads no properties and returns the label or 404). Hiding or unhiding a tag whose (name, hidden) twin exists merges the two (relinks entries, deletes this tag).
  7. Trash: `DELETE /api/entries/{id}` (soft), `GET /api/trash`, `POST /api/trash/{id}/restore`, `DELETE /api/trash/{id}` (only entries already in the trash), `DELETE /api/trash` (normal mode leaves hidden trashed entries alone). Permanent delete is native SQL, so `ON DELETE CASCADE` does the work.
  8. `Entry` has `@DynamicUpdate` (a normal-mode update never writes the `hidden` column); `hibernate.default_batch_fetch_size: 100`.
  9. Frontend: `auth/` (service; guard on every page except login; 401 interceptor → /login) and `entries/` (model, service, `EntryFormComponent` generated from /api/fields, `LabelChipsComponent` with autocomplete, `HiddenIconComponent`). Full mode is recognised only from the data: `FieldService.canHide()` (the `hidden` field is in /api/fields) and `hidden` properties on entries and labels. The Add page is a plain manual create form for now; step 4 puts the TMDB stepper in front of it. Routes are lazy-loaded (initial bundle 382 kB; it was over the 500 kB warning budget otherwise). The login field submits on Enter explicitly.
- Left open for later steps: the duplicate-check endpoint and TMDB preview (step 4), search (step 6), tasks (step 7) and export (step 8) each need normal-mode tests with hidden data. The generic GET test covers new GET endpoints automatically, but POST endpoints (search, import preview) need their own. The "Currently watching" list filter comes with step 5.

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

