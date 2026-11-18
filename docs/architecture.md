# Architecture

How the code is organised, and the rules every step follows. [plan.md](plan.md) says *what* the app does; this file says *where* code goes and *why*. Introduced by step 3R (refactor to a layered architecture). All later steps follow it, in the backend and the frontend.

## Backend

Package by layer, under `com.pmdb`:

```
com.pmdb
  controller/            thin @RestControllers (HTTP only) + ApiExceptionHandler (@RestControllerAdvice, one error format)
    dto/<resource>/      request and response records: entry, auth, label, field, tmdb (+ PageResponse, ErrorResponse)
    mapper/              entity / model → response DTO, request DTO → service input (MapStruct)
  service/               plain @Service classes: all business rules
  model/
    entity/              JPA entities
    enums/               enums
    field/               field domain types: FieldMetadata, FieldType, FieldKind, Operator, AppliesTo, FieldState, @EntryField
    tmdb/                TMDB v3 response records (service-internal; only TmdbClient / TmdbMapper read them)
    search/              the search tree: SearchQuery / SearchFilter (as sent, unchecked), CheckedSearch / CheckedFilter
                         (checked by SearchService), GroupOperator, SortDirection
    properties/          @ConfigurationProperties records: AuthProperties, TmdbProperties (plain values, read by services and security)
    (root)               plain model records passed between layers: SessionContext (who is asking: normal or full),
                         EntryInput, EntryWithStates, ComputedValues, EntryListQuery, LoginResult,
                         SeasonInfo, SimilarEntry, TmdbValues, TmdbSearchHit, TmdbDiff
  repository/            Spring Data JPA interfaces
    spec/                Specifications: VisibilitySpecs, EntrySpecs, LabelSpecs, SpecificationBuilder (search tree → Specification)
  security/              session cookie, SessionAuthFilter, SessionContext argument resolver, session cleanup job,
                         hash-password command, password-hash startup check (the login rules, LoginRateLimiter and
                         SessionTokens, are in service/ next to AuthService)
  config/                Spring configuration only (security chain, MVC, cache)
                         (CacheConfig: one TMDB cache per kind and mode, -normal / -full, picked by the
                         fullAccess argument services pass to TmdbClient, so full mode never warms normal mode's cache;
                         the cache names are constants on TmdbClient)
  exception/             exception types (FieldValidationException, NotFoundException, ...); depends on nothing
```

There are no feature packages (`entry/`, `auth/`, `tags/`, ...). `security/`, `config/` and `exception/` are supporting packages, not layers. The package graph has **no cycles**, supporting packages included (review R26): `security/` depends only on `service/` and `model/`; `config/` wires `security/` and `service/`, and nothing depends on `config/`; `exception/` depends on nothing.

### Layer rules

- **Allowed dependencies: controller → service → repository.** Every layer may use `model/`. Controllers never touch repositories. Services and repositories never import anything from `controller/`, so they never see a DTO.
- **Controllers** only do HTTP: read and validate the request DTO (Bean Validation), call **one** service method, map the result to a response DTO. No business logic, no repository access, no `JsonNode`.
- **DTOs are the API contract** and live only in `controller/dto/`. They are records (the entry request is a small class, see "PATCH" below), never JPA entities, and never used outside `controller/`. A controller never returns an entity.
- **Mappers** (`controller/mapper/`, MapStruct with `unmappedTargetPolicy = ERROR`, so a forgotten property fails the build) turn model types into response DTOs and request DTOs into service inputs. This is also where the **response type is chosen by mode**: `FullEntryResponse` / `FullLabelResponse` (with `hidden`) for full sessions, `EntryResponse` / `LabelResponse` (no `hidden` property at all) for normal sessions.
- **Services** hold every business rule: field states and unknown markers, "create needs every applicable field confirmed", hidden-link rules for tags and genres, "`hidden` is only writable in full mode", the trash rules, login. They take and return model types (entities, enums, model records) and never import `controller/`. No interfaces, just classes.
- **Repositories** are Spring Data interfaces (`JpaRepository` + `JpaSpecificationExecutor`). Queries are Specifications or `@Query`; nothing outside `repository/` builds JPQL or touches the `EntityManager`.
- `SessionContext` is passed **explicitly** from the controller (it is a controller method parameter, resolved by `SessionContextArgumentResolver`) into every service and repository call that returns entries, tags, genres or counts. There is no static "current session" lookup.
- An ArchUnit test (`ArchitectureTest`) enforces this: no feature packages; controller → service → repository; nothing outside `controller/` uses `controller.dto`; controllers don't depend on entities or repositories; no `EntityManager` and no Criteria API (`jakarta.persistence.criteria`) outside `repository/`; no `JsonNode` in controllers; `model/` depends on no other layer; no package cycles between the top-level packages, without exceptions; no reflection on entity values (`java.lang.reflect.Field` get/set, `Method.invoke`, `MethodHandle.invoke*`, Spring's `BeanWrapper`, `DirectFieldAccessor`, `ReflectionUtils`); outside `repository/`, the repositories of entries, labels and watch data are only called through methods that take a `SessionContext` (plus `save` / `flush`); no repository method takes a `boolean fullAccess` except the native `EntryRepository.similarTitles` (parameter names from `-parameters`).

### Hidden filtering: one mechanism

Hidden mode is security-relevant (plan.md → Feature 3 and its leak checklist). The filtering mechanism is **`VisibilitySpecs`, taking the `SessionContext`**, composed into every repository query. The normal-mode predicate for entries exists once, `VisibilitySpecs.ownerVisibleTo` (review R24); do not add a second way.

- `VisibilitySpecs.visibleTo(ctx)`: `hidden = false` on `Entry` in normal mode, nothing in full mode. A `PredicateSpecification<Entry>`, so it composes into reads, counts, pages and deletes alike.
- `VisibilitySpecs.ownerVisibleTo(ctx, entryPath, cb)`: the same predicate on the entry a row belongs to (a `Path<Entry>`, e.g. `root.get("entry")` of a watch event, watchthrough or season); `entryVisibleTo(ctx)` is it as a `Specification` on `root.get("entry")`. `visibleTo` uses it too.
- `VisibilitySpecs.tagVisibleTo(ctx)` / `genreVisibleTo(ctx)`: in normal mode a label is visible only if it is not hidden itself **and** at least one visible, non-deleted entry carries it (an `EXISTS` subquery). Otherwise a tag created in full mode for a hidden entry would show up in normal mode. `genreHiddenFrom(ctx)` is the inverse question for the TMDB preview (`GenreRepository.tmdbGenreIdsHiddenFrom`: the hidden genres in normal mode, none in full mode).
- Repository **default methods** take the `SessionContext` and always add the visibility spec, e.g. `EntryRepository.findLive(ctx, id)`, `findLive(ctx, filter, pageable)`, `findInTrash(...)`, `deletePermanently(ctx, id)`, `TagRepository.search(ctx, q, limit)`, `WatchEventRepository.findForEntry(ctx, id)`, `WatchthroughRepository.findAllRunning(ctx)` (the entry fetched, `ownerVisibleTo` on the fetch join), `SeriesSeasonRepository.findForEntries(ctx, ids)`.
- **Aggregates** (computed values: `max(watched_on)`, season count and episode sum), which a Specification can't group, are Criteria queries in small Spring Data **fragments** inside `repository/` (`WatchEventAggregates` / `SeriesSeasonAggregates` and their `…Impl`), and they filter with `ownerVisibleTo` like everything else. The watchthrough statuses for the computed `watchthroughStatus` are a plain Specification query mapped to `StatusRow`.
- **One documented exception:** the native pg_trgm query `EntryRepository.similarTitles` takes a `boolean fullAccess` and uses `(:fullAccess or e.hidden = false)`; it has a "Use X" Javadoc and is only reachable through `findSimilarTitles(ctx, ...)` (enforced by `ArchitectureTest.REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT`). `ArchitectureTest.NO_FULL_ACCESS_FLAG_IN_REPOSITORIES` makes sure no other repository method takes a `boolean fullAccess`. Deliberate non-filtering methods: `GenreRepository.findForLinking(ctx, ...)` (link-only, the result is never returned) and `remove(ctx, x)` (the caller got `x` through a `ctx` method, so `ctx` is only null-checked).
- Services only call those `SessionContext` methods (ArchUnit checks it). A hidden entry in normal mode is simply not found: the service throws `NotFoundException`, which is a bare 404, identical to a nonexistent id. Never 403, never "already exists".
- **Writes:** `hidden` is ignored unless the session is full. This is enforced in the service (`EntryService` and `LabelService.update` ignore it for normal sessions; the mappers also only pass it on for full sessions, via `HiddenFlag.parse`). In requests, `hidden` is read as a raw value and only interpreted in full mode, so in normal mode even a malformed `hidden` is ignored exactly like an unknown property (a typed `Boolean` would turn `"hidden":"x"` into a 400 and reveal the property). The list's `?hidden=` filter follows the same rule (`EntryMapper.hiddenFilterOf`): normal mode ignores any value, full mode accepts `true` / `false` and answers anything else with 400 `hidden` (review R16). `Entry` has `@DynamicUpdate`, so a normal-mode update never writes the `hidden` column.
- Normal-mode edits of tags and genres only replace the visible labels; hidden links stay untouched (`LabelService.apply`); the label lists in responses come from `LabelService.visibleTags` / `visibleGenres`.
- **TMDB genres are linked by `tmdb_genre_id`** (`EntryRequest.tmdbGenreIds`, on create and when taking TMDB's genres over): `GenreRepository.findForLinking(ctx, tmdbGenreId)` finds the one genre row of a TMDB genre *whether it is hidden or not*, so normal mode links a hidden genre instead of creating a visible duplicate (`tmdb_genre_id` is unique). In normal mode the title's TMDB genres whose genre is hidden are linked as well (the preview left them out, so the client couldn't pick them). The link is never shown: responses, lists, autocomplete, the preview and the diff all filter hidden genres as before, so normal mode sees exactly what it would see without the hidden genre. `findForLinking` results are only ever linked, never returned.
- The response type is chosen by mode in the mapper (see above); the label lists in `EntryWithStates` are already filtered for the session by the service.
- The frontend never knows the mode: the full-mode icon and the hide toggles are rendered only when a response carries the `hidden` property (or `/api/fields` lists the `hidden` field).

### Specifications compose

`repository/spec/` holds small, reusable building blocks:

- `VisibilitySpecs`: `visibleTo(ctx)`, `ownerVisibleTo(ctx, entryPath, cb)` / `entryVisibleTo(ctx)` (rows reached through their entry), `tagVisibleTo(ctx)`, `genreVisibleTo(ctx)`, `genreHiddenFrom(ctx)`, `linkedLabelVisibleTo(ctx, label, cb)` (a label joined from an entry the session already sees: normal mode only if not hidden)
- `WatchSpecs`: `ofEntry(id)`, `ofEntries(ids)`, `hasId(id)` for watch events, watchthroughs and seasons; `running()`, `ofLiveEntryVisibleTo(ctx)` (fetches the entry) for watchthroughs
- `EntrySpecs`: `notDeleted()`, `inTrash()`, `hasId(id)`, `ofType(type)`, `appliesTo(appliesTo)`, `hiddenIs(flag)` (full mode only), `hasStatus(status)`, `statusIsMissing()`, `hasValue(attr)` / `isUnknown(key, attr)` / `isMissing(key, attr)` (field states of a column), `hasLabel(ctx, collection, names)` (EXISTS on a label the session may see), `quickFilter(filter)` (Watchlist / Watched / Currently watching / Status needs input), `currentlyWatching()` (EXISTS on an IN_PROGRESS watchthrough; a `Specification`, so `quickFilter` returns a `Specification` too)
- `SpecificationBuilder`: the dynamic search's tree → `Specification<Entry>` and its `Sort` (see "Dynamic search")
- `LabelSpecs`: `nameContains(q)`, `hasId(id)`, the sort `BY_NAME`

Entry specs are `PredicateSpecification`s, so they also compose into counts and deletes (`DeleteSpecification`); label visibility needs a subquery and is a `Specification`. A null argument means "no restriction" (`unrestricted()`), so optional filters compose without `if`s. Sorting is a Spring Data `Sort` (case-insensitive title, `nullsLast` for the release date).

A service builds a filter from them (e.g. `EntrySpecs.ofType(t).and(EntrySpecs.quickFilter(f))`) and hands it to a repository default method, which adds `visibleTo(ctx)` and `notDeleted()`. Step 6 (dynamic search) builds its query tree out of the same blocks and passes the result through the same repository method, so the trash and hidden filters are always applied.

### Field metadata and field states

- `@EntryField` on an `Entry` column declares a stored field (key, label, type, appliesTo, min/max, required, fullAccessOnly). Tags, genres and the computed fields are registered by hand.
- `FieldMetadataService` builds the list of `FieldMetadata` at startup by reading those **annotations** (metadata only) and checks it against the `field_definition` rows (the startup check). It only holds metadata, for `GET /api/fields`, validation, search and tasks. There are no reflection reads or writes of entity values anywhere.
- `FieldStateService` works on typed entities. It has one explicit table of column accessors (`key → getter, setter, request value`, as method references); at startup it checks that every column field in the metadata has an accessor and vice versa, so a forgotten accessor stops the app like a forgotten `field_definition` row.
  - **Reading:** KNOWN = the column has a value; UNKNOWN = null and a marker in `entry_unknown_field`; MISSING = null without marker. Tags and genres are KNOWN when the entry has at least one label visible to the session, else MISSING. Computed fields (`ComputedValuesService`, one query per batch, filtered on `hidden` again) are KNOWN when they have a value, else MISSING. The result is a `Map<String, FieldState>` for every field of the mode that applies to the entry's type.
  - **Writing** (one transaction, validate everything first, change nothing on any error): a value → set it and delete the marker; a key in `unknownFields` → null the column and insert the marker; a key present with `null` → null the column and delete the marker (MISSING). Required fields (`type`, `title`) can't be unknown or cleared, `type` of an existing entry can't change, fields of the other entry type and read-only fields are rejected, numbers are checked against min/max, text is trimmed and blank counts as empty.
  - **Create** additionally requires every applicable `needs_input` field to be KNOWN or UNKNOWN, so a new entry starts without a task.
- `EntryService` returns `EntryWithStates` (entity, session-filtered tags and genres, computed values, field states). The mapper turns it into `EntryResponse` / `FullEntryResponse`: typed fields plus `fieldStates {key: KNOWN|UNKNOWN|MISSING}`.

### API shape

- **Requests** are typed DTOs, validated with Bean Validation. `EntryRequest { type, status, title, originalTitle, releaseDate, description, posterPath, tmdbId, runtimeMinutes, seriesStatus, tags, genres, tmdbGenreIds, seasons, unknownFields, hidden }`. Tags and genres are lists of names, linked to existing labels ignoring case (an existing label keeps its spelling, case variants in one request count once; normal mode still never links a hidden label; review R12). `tmdbGenreIds` are TMDB genre ids of the entry's TMDB title (checked against TMDB, 400 `genre` otherwise; needs `tmdbId`), resolved by the server: the genre with that `tmdb_genre_id`; else a genre without TMDB id with the same name (ignoring case) gets the id, if it is the only candidate (normal mode only considers genres it can see, `genreVisibleTo`: not hidden and carried by a visible live entry, so a genre only hidden or trashed entries carry never counts; full mode considers all); else a new genre with the id. `genres` and `tmdbGenreIds` both set the field `genre`; together the entry gets the union. TMDB values (preview, diff) carry genres as `{tmdbGenreId, name}`, and the frontend sends TMDB's genres back by id (`utils/tmdb-values.ts` → `withTmdbGenreIds`). `seasons` (series only, `[{seasonNumber, episodeCount}]`) is no field: when present it replaces all `series_season` rows of the series (empty removes them); `seasonCount` / `totalEpisodes` are computed from them.
- **PATCH semantics: only properties present in the JSON change.** `EntryRequest` records which properties were present: Jackson only calls the setter of a property that is in the body, and each setter adds its field key to `getPresentFields()`. So `{"description": null}` clears the description (MISSING), a missing `description` leaves it alone, and `{"unknownFields": ["description"]}` marks it unknown. No extra dependency, plain JSON for the client, and the mapper passes the set on to the service as `EntryInput.present()`. Create uses the same request: a field that is absent or `null` is MISSING.
- **Responses:** `EntryResponse` has the typed fields (absent when empty), the computed fields (`lastWatched`, `seasonCount`, `totalEpisodes`, `watchthroughStatus`), `tags` and `genres` as `{id, name}` labels, timestamps and `fieldStates`. `FullEntryResponse` additionally has `hidden`, and its labels are `{id, name, hidden}`. Lists are `PageResponse {items, total, page, size}`.
- Field keys are the property names, except that the field keys `tag` / `genre` are the properties `tags` / `genres`. `fieldStates`, `unknownFields`, `/api/fields` and error keys always use field keys.
- **Errors** (`ApiExceptionHandler`, one format): 400 `{"errors": {fieldKey: message}}` for validation errors from the service, Bean Validation, unreadable or mistyped JSON and bad parameters; a missing required parameter is 400 `{"errors": {param: "is required"}}`; a bare 404 for anything the session can't see (also a TMDB id TMDB doesn't know in search/preview); 503 `{"errors": {"tmdb": message}}` when TMDB is not configured, rejects the key or can't be reached; bare 401 / 429 from security and login; 400 `{"errors": {"request": "The change conflicts with another change; reload and try again"}}` for a `DataIntegrityViolationException` (e.g. two concurrent "start watchthrough" requests hitting `watchthrough_one_in_progress_idx`; the constraint is never named in the response, and only its name is logged); a bare status for Spring MVC's own failures (405 with `Allow`, 415, 404 for an unknown path); a bare 500 for anything else, whose class and stack trace are logged with method and path only (never query string or body). No response uses Boot's default error body. Messages only ever describe what the client sent.

### Watch tracking

- `WatchEventService` (movies) and `WatchthroughService` (series) load the entry through `EntryService.load(ctx, id)`, so a hidden entry in normal mode, a trashed one and a nonexistent one are the same bare 404 for every watch call, including `GET /api/continue-watching` (`WatchthroughRepository.findAllRunning(ctx)` joins to the entry and filters on `hidden` and `deleted_at`). The watch repositories only take events and watchthroughs through methods with a `SessionContext` (`findForEntry`, `findOwned`, `findRunning`, `remove`, ...); an event or watchthrough is only reachable through its own entry's URL.
- The status change is one method: `FieldStateService.markWatched(entry)` sets WATCHED from WANT_TO_WATCH or null and removes the unknown marker on `status`; it is called when a viewing is logged or a watchthrough is started, never reverted (deleting a viewing or abandoning leaves WATCHED).
- Endpoints: `GET|POST /api/entries/{id}/watch-events`, `PUT|DELETE /api/entries/{id}/watch-events/{eventId}`; `GET|POST /api/entries/{id}/watchthroughs`, `PUT /api/entries/{id}/watchthroughs/{wid}/progress`, `POST .../{wid}/finish|abandon`, `DELETE .../{wid}`; `GET /api/continue-watching` (`[{entry, watchthrough}]`, the entry in the session's shape). The DTOs in `controller/dto/watch/` never have a `hidden` property. A watchthrough response carries `seasonEpisodes`, `episodesWatched` and `totalEpisodes` when the series has season data ("S2E5 of 8 · 13/24 episodes").

### Dynamic search

`POST /api/entries/search` (plan.md → Feature 2). The layers:

- **DTO** `controller/dto/search/FilterNode`: a sealed interface, `Group {op, children}` | `Condition {field, cmp, value}`, deserialized by Jackson with `DEDUCTION` (the properties decide the type; an unreadable node is the usual 400). `SearchRequest {filter, sort, page, size}`, all optional. `SearchMapper` maps it to the unchecked model tree `SearchQuery` / `SearchFilter` (shape only; `value` stays a raw JSON value).
- **Service** `SearchService.check(ctx, query)` checks everything against `FieldMetadataService.find(key, ctx.fullAccess())`: a field the mode doesn't know (in normal mode also `hidden`) is `is not a known field`, exactly like a nonexistent key, for conditions and sort orders; the operator must be one of the field's `operators()`; values are converted to the value type (one value; `[from, to]` for BETWEEN with from ≤ to; a non-empty list of at most 100 for IN; no value for HAS_VALUE / IS_UNKNOWN / IS_MISSING; text at most 200 characters; numbers whole). Limits: 6 levels (root = 1) and 100 nodes. Empty groups place no restriction and are dropped; single-child groups collapse. Sort: at most 3 orders over `FieldMetadata.sortable()` fields (searchable columns except LONG_TEXT; `sortable` is also in `/api/fields`), then title and id as tie-breakers, entries without a value last, text ignoring case. Page and size are clamped like the list (size 1 to 200, default 50). Errors are one `FieldValidationException` keyed by the position in the request (`filter.children[1].value`, `sort[0].field`); messages never echo a field key.
- **Repository** `SpecificationBuilder.build(ctx, checkedFilter)` turns the checked tree into a `Specification<Entry>`; `SearchService.search` runs it through `EntryRepository.findLive(ctx, spec, pageable)`, so `visibleTo(ctx)` and `notDeleted()` are always added, and the page total counts the same entries. Rules: every condition is also restricted to the entry types its field applies to (`EntrySpecs.appliesTo`), so IS_MISSING on the runtime never matches a series. Columns: comparisons on the column (SQL null never matches, also not NEQ); text EQ / NEQ / IN ignore case, CONTAINS is a case-insensitive substring with LIKE wildcards escaped; HAS_VALUE / IS_UNKNOWN / IS_MISSING use the column and the unknown marker. Tags and genres: `EntrySpecs.hasLabel` (correlated EXISTS, no duplicate rows) on a label the session may see, names ignoring case: EQ = has it, NEQ = doesn't have it, IN = has any, HAS_VALUE = has any, IS_MISSING = has none; in normal mode a hidden label matches nothing, exactly like one that doesn't exist. Computed fields: correlated subqueries with the same definitions as `ComputedValuesService` (`max(watched_on)`; season count and episode sum, which have no value without season rows; the deciding watchthrough: the IN_PROGRESS one, else the most recently created). `SpecificationBuilder.COMPUTED_FIELDS` must list every computed field (a test checks it).
- **Response**: `PageResponse<EntryView>` in the session's shape, exactly like `GET /api/entries` (the entries go through `EntryService.withStates`).

## Frontend

By type, under `frontend/src/app/`:

```
models/        interfaces and types only, matching the backend DTOs (entry, field, label, tmdb, watch, search); no logic
services/      the only place that uses HttpClient: auth, entry, field, label, trash, tmdb, watch, search
pages/<name>/  one folder per route: login, list, detail, add (the TMDB stepper), refresh (comparison screen), continue (Continue watching), trash, search, tasks
components/<name>/  reusable components: entry-form, label-chips, value-or-unknown, hidden-icon, similar-entries,
               tmdb-results, tmdb-preview, entry-card, tmdb-diff, watch-log, watchthrough-panel,
               query-group (recursive AND / OR group), query-condition (field, operator, value widgets)
guards/        auth.guard
interceptors/  auth.interceptor
utils/         pure functions: field-format, field-values (entry ↔ form values ↔ request), tmdb-values (TMDB values, posters, errors),
               search-query (editable query ↔ filter tree JSON, operator labels, value shapes),
               label-suggestions (tag / genre suggestions per kind, latest query wins; gets the search function passed in)
testing/       test fixtures only, never imported by application code
```

- **`HttpClient` only in `services/`.** Pages load data through services.
- **The last request wins.** A page that reloads on every filter, sort, page or keystroke sends its requests through a `Subject` with `switchMap` (subscribed in the constructor with `takeUntilDestroyed`), so an older response that arrives late is dropped (`ListPage`, `SearchPage`). Tag and genre suggestions use `utils/label-suggestions.ts` `labelSuggestions(labelService.search.bind(labelService))` (add, detail, search), which does the same per kind.
- **Pages** are routed, load data through services and compose components. **Components** have inputs and outputs only; they never call a service that hits the API. (The label chips emit the typed query; the page asks the label service and passes the suggestions back in.)
- Every page and non-trivial component has separate `.ts`, `.html` and `.scss` files and a `.spec.ts`.
- Models mirror the backend DTOs. The form works with per-field values (`FieldValue`: `{state, value}`); `utils/field-values.ts` converts an entry response into form values and form values into an `EntryRequest`.
- Full mode is only ever recognised from the data: the `hidden` property on entries and labels, and the `hidden` field in `/api/fields`.
- The query builder edits a `QueryGroup` (models/search.model.ts; values as input text) held in one signal by the search page; every change produces a new object (`model()` two-way binding, `withChild`). `utils/search-query.ts` `toFilter` converts it to the request: values to the field's type, incomplete conditions and empty groups left out. `buildFilter` also returns the request position of each condition (`filter.children[1]` → the condition's `id`), because the backend keys its errors by request position, which differs from the screen when something was left out; `splitSearchErrors` puts a condition's `field` / `cmp` / `value` errors under its row (`QueryGroupComponent` `errors` → `QueryConditionComponent` `error`), everything else (sort, limits, a group's operator) stays in the list above the results. Fields, operators, widgets and enum options come from `/api/fields`, so the builder offers the `hidden` field only in full mode. Tag and genre suggestions follow the component rule: the condition emits the typed text, the page asks `LabelService` and passes the suggestions down.
- No feature folders (`auth/`, `entries/`, `fields/`).

## Checklist: adding a new field

Example: a `rating` (NUMBER, 1 to 10, all types, needs input).

1. **Migration** `V<n>__add_rating.sql`: `ALTER TABLE entry ADD COLUMN rating int;`, a matching `CONSTRAINT entry_rating_check CHECK (rating BETWEEN 1 AND 10)` (the database must not be looser than the API; V1 has `entry_runtime_check` for the same reason) and the `field_definition` row (`'rating', 'ALL', true, <version>`). Never edit an applied migration.
2. **Entity:** the column on `Entry` with `@EntryField(key = "rating", label = "Rating", type = FieldType.NUMBER, min = 1, max = 10)` and a getter and setter.
3. **Accessor and input:** one line in the accessor table of `FieldStateService` (`column("rating", Entry::getRating, Entry::setRating, EntryInput::rating)`) and the new component in the model record `EntryInput` (its canonical-constructor order and Javadoc; the `toInput` mapper is generated, so nothing else changes there).
4. **Request and response DTOs:** the property in `EntryRequest` (field, getter, and a setter that calls `present("rating")`; Bean Validation `@Min(1) @Max(10)` matching the annotation), and the component in **both** `EntryResponse` and `FullEntryResponse`. MapStruct does **not** catch a response DTO that forgot the property (it only fails on target properties without a source); `FieldPlumbingTest` does.
5. **Frontend model:** the property in `Entry` and `EntryRequest` (`models/entry.model.ts`). The form, the detail page, `utils/field-values.ts` / `field-format.ts` and the query builder render from `/api/fields`, so they need no change unless the field needs a special widget. The search and sort need nothing either for a column field (operators come from its type); a new **computed** field also needs a rule in `SpecificationBuilder.computed` and its key in `COMPUTED_FIELDS`.
6. **Test fixtures**, if specs should cover the field: `frontend/src/app/testing/test-fields.ts` and `test-entries.ts`.
7. **If TMDB provides the field:** `TmdbMapper`, `model/TmdbValues`, `controller/dto/tmdb/TmdbValuesResponse`, one entry in the field table `TmdbService.FIELDS` (key, value, the types it applies to; the diff loops over it), the record component in `TmdbValues` plus one `keys.contains` in `TmdbValues.only`, frontend `utils/tmdb-values.ts` (`TMDB_PROPERTY`), `models/tmdb.model.ts`, and the card in `components/tmdb-preview` if it should show the field.
8. **From step 8 on (export / import):** the export and import DTOs.
9. **Tests:** the startup checks (metadata vs `field_definition`, accessor table vs metadata), `EntryRequestValidationTest` (Bean Validation vs `@EntryField` min/max) and `FieldPlumbingTest` (every column and computed field is a component of `EntryResponse` / `FullEntryResponse`; every column field is in `EntryInput` and has a setter on `EntryRequest`) catch most omissions. Add a test for the new field's own rules.
