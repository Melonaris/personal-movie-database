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
| 20 | Director and creator | opus | high |
| 21 | Studio and network | opus | high |
| 22 | Actors page | opus | high |
| 23 | Entry ranking (replaces the manual rating) | opus | high |
| 24 | Quick actions from the library (context menu) | opus (one session, no subagents: the coordinator's brief) | high |
| 25 | Genres page | haiku design session, one opus subagent for the build, then the user's review fixes in the same session | high |
| 26 | Entry page as hero and tabs | opus, one subagent per sub-task | high |
| 27 | Actor picture tasks (Tasks page section, "Assign a picture" / "Leave empty") | opus | high |
| 28 | Collections (design awaiting approval) | per sub-task: opus for the data model, hidden mode, search, export and the add wizard; sonnet for the pattern-following pages and the demo; fable or opus for the self-review | per sub-task |

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R and 12 to 27 are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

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

## Step 28: Collections
**Source:** [plan.md](plan.md) → Feature 20 (status: design awaiting approval; build only after the user's go-ahead) · **Branch:** `feature/collections` · **Model:** per sub-task, below. One subagent per sub-task (or a few consecutive sub-tasks of the same model together), like step 19; the coordinator verifies after each.

Every sub-task leaves a working build: a new GET gets its `SAMPLE_QUERY` entry and a new non-GET its `WRITE_ENDPOINT_TESTS` line in the sub-task that adds it (with at least a plain normal-mode test), so `HiddenModeLeakTest` stays green; the dedicated leak tests follow in 28.4. Frontend sub-tasks keep the architecture check (`check-architecture.mjs`, run as `pretest`) and the build check (`npm run check:build`) green.

- 28.1 **Data model and repositories** (opus, high): rename the generic word first (`FieldMetadata.collection()` and the `collection` parameters of `EntrySpecs.hasLabel` / `namesFilmmaker` and `VisibilitySpecs.labelVisibleTo` → `association`; a pure rename, its own commit). `V14__collections.sql` (the four tables, CHECKs, indexes); `EntryCollection`, `CollectionChild`, `CollectionMember`, `CollectionReach` (read-only); the repositories with `SessionContext` methods (`find`, `findAllVisible`, `childrenOf`, `visibleParentsOf`, `collectionsOfEntry`, `hasContentHiddenFrom`, the link-only `reaches`), `CollectionReachRepository.rebuild()` (the one native `WITH RECURSIVE` write); `VisibilitySpecs.collectionVisibleTo` and the reach `EXISTS` helper; `ArchitectureTest` (`GUARDED_REPOSITORIES`, `reaches` in `LINK_ONLY_CALLERS`, `rebuild` only from `CollectionService` / `ImportService`). `CollectionReachTest` (rebuild against a Java recomputation on hand-built graphs: several parents, hidden in the middle, (c, c) rows).
- 28.2 **Service and endpoints: collections and links** (opus, high): `CollectionService` (create, edit with `parentIds` keeping hidden parents, child links, the loop check under `pg_advisory_xact_lock`, the top-level rules and the normal-mode rescue, rebuild after every write), `CollectionController` (`GET` list and one, `POST`, `PATCH`, `PUT` / `DELETE .../children/{childId}`), DTOs (`CollectionResponse` / `FullCollectionResponse`, detail, request with raw `hidden`), `CollectionMapper`; counts and collage through `CollectionAggregates`. `CollectionApiTest` for these; `CollectionReachTest` adds the top-level invariant after every write and the concurrent loop case.
- 28.3 **Members, delete, the entry's collections, `collectionIds`** (opus, high): `PUT` / `DELETE .../entries/{entryId}`, bulk `POST .../entries`, `DELETE /api/collections/{id}` with strip-and-hide, `GET /api/entries/{id}/collections`, `collectionIds` on `POST /api/entries` (one transaction, 400 `collectionIds[n]`); trash and restore keep memberships (a test), permanent delete cascades. `CollectionApiTest` extended.
- 28.4 **Leak tests** (opus, high): the ten `HiddenModeLeakTest` cases of Feature 20 → "Tests" (incl. residual risks 10 and 11) with the seed of hidden collections, children, parents and members; check that every write endpoint's line names its real covering test.
- 28.5 **Search kind** (opus, high): `FieldKind` / `FieldType.COLLECTION`, `collection` and `directCollection` in `handRegistered`, `SpecificationBuilder` → `EntrySpecs.inCollection(ctx, ids, direct)`, the operators and limits; `/api/fields` shows both keys; `CollectionSearchTest` plus the leak case for hidden ids (if 28.4 left it to this step).
- 28.6 **Export and import, version 9** (opus, high): `ExportCollection` / `FullExportCollection` / `ImportCollection`, `ExportResponse.VERSION` and `READABLE_VERSIONS`, `ImportMapper` checks and `hiddenAt`, the import's top level and one rebuild, the preview's count; `ExportImportTest` (seed and round trip), the leak export case, `RankingExportImportTest` and other version assertions updated.
- 28.7 **Add dialog to `dialogs/add/`** (sonnet, medium): move `pages/add/` → `dialogs/add/` unchanged in behaviour; `check-architecture.mjs` allows several page importers for `dialogs/` (type-only import plus `import()`, never a route, the four files) and its self-test cases; architecture.md's folder list and "Dialog content"; all add specs green.
- 28.8 **Frontend model, service and shared components** (sonnet, medium): `models/collection.model.ts`, `services/collection.service.ts`, `utils/collection-graph.ts`, `collection-picker`, `collection-cover`, `collection-card`, `collection-form`, `collection-dialog`, `collection-pick-dialog`, the six full slots (stand-ins and `.full` files, both full configurations of `angular.json`), the icons; specs for each, both variants.
- 28.9 **Collections page** (sonnet, medium): the route, the top-bar link, `pages/collections/` with the Show dropdown (All / Top level), search, sort, Only hidden, the card menu (Edit, Add to collection, New sub-collection, Delete, full Hide / Show), `utils/collections-query.ts`; specs.
- 28.10 **Collection page** (sonnet, medium): `pages/collection/`, `collection-header`, the breadcrumb with `via`, the Show filter, children and entries with their menus and Undo, Open in library, delete navigation, `utils/collection-query.ts`; specs. The Add entries button comes with the Fill step in 28.12 (not shown until then).
- 28.11 **Entry page tab and library row menu** (sonnet, medium): the Collections tab (absent when empty, the `?tab=` fallback, Remove, the selection rules), the hero's Add to collection…, the library row menu's Add to collection…; specs (`detail.page`, `entry-hero`, `list.page`).
- 28.12 **Add wizard and Fill step** (opus, high): the choice step, the New collection step, `collection-fill` (add new, add from the library, added so far, Done), collection mode (the line, Back to the collection, Create returning to Fill, the U7 note on the row), Several entries (back to Title, Added so far, Done), the `similar-entries` action and "Already in", the closing rules for both openers, the collection page's Add entries button, the deferred ranking hand-over and the one overlay run over several entries (`ranking-overlay.service`); `dialogs/add/add.page.spec.ts` and the openers' specs.
- 28.13 **Collections row in the entry steps** (opus, high): the row in Check and Add by hand (One entry and Several entries only), the Preview summary, `collectionIds` in the create request (`models/entry.model.ts`, the request building); specs for both paths and the absence in collection mode.
- 28.14 **Library filter widget** (sonnet, medium): `field.model.ts` (`'COLLECTION'`, `'collection'`), the operator words in `utils/search-query.ts`, the `query-condition` widget with "Unknown collection", `collections` passed through `advanced-panel` and `query-group`, loading in `ListPage`; specs.
- 28.15 **Demo seed** (sonnet, medium): seed.json version 9 with the cases of Feature 20 → "Demo seed", `DemoService.reset` wipes collections, `DemoSeedCoverageTest.collections()`; the demo tests green (`./mvnw -q test -Pdemo -Dtest='Demo*Test'`).
- 28.16 **Docs, full suites, demo check** (sonnet, medium): plan.md Feature 20 as built (status, an "As built (step 28): closest readings" list), architecture.md "Collections (step 28)" as built, CLAUDE.md's architecture rules name the new link-only and maintenance methods (the coordinator edits CLAUDE.md), future-features.md, the full backend and frontend suites, a check on the throwaway demo in both modes (CLAUDE.md → Commands), the archive moves.
- 28.17 **Self-review** (fable or opus, high): read-only review of the step's diff against plan.md Feature 20, CLAUDE.md and architecture.md, focused on hidden mode (every new query, the delete and rescue rules, the reach rebuild, the build check); S-sized findings fixed directly, the rest into progress.md's "Review notes".

**Done when:** every sub-task is ticked; the full backend suite (incl. `ArchitectureTest`, `HiddenModeLeakTest` with the ten collection cases, `CollectionReachTest`) and `npm test -- --watch=false` (both spec variants, all builds, both checks) are green; the reach table always equals its recomputation and the top-level invariant holds; the demo shows every seed case in both modes; plan.md, architecture.md and progress.md describe what was built; nothing is pushed.
