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

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R, 12, 13 and 14 are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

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

## Step 15: Composer
**Model:** opus, high, built by the main session itself (the user's instruction of 2026-11-22: one session, no subagents) · **Source:** plan.md → Feature 6 (and the Data model, Feature 4, Backup & export lines naming it) · **Runs after:** step 14

- 15.1 Design in plan.md (Feature 6, Data model, Feature 4, Backup & export, leak checklist, residual risk 6), this step, the progress.md checklist; **the user approves before any code**.
- 15.2 Database and model: `V6__composer.sql` (table, unique `lower(name)`, unique `tmdb_person_id`, CHECKs, `entry.composer_id` with index, the `field_definition` row), entity `Composer`, `Entry.composer`, `ComposerRepository` (`search(ctx, q, limit)`, link-only `findForLinking` by TMDB person id and by name), `VisibilitySpecs.composerVisibleTo`. Tests: a migration test (CHECKs, unique name ignoring case, FK restrict), `VisibilitySpecsTest` (only-hidden, only-trashed, unused composers), `ArchitectureTest` green (link-only rule extended).
- 15.3 The REFERENCE field: `FieldType.REFERENCE`, `FieldKind.REFERENCE`, the hand-registered `composer` in `FieldMetadataService`, its state in `FieldStateService` (KNOWN / MISSING, no unknown), `EntryRequest.composer` with linking by name in a `ComposerService`, `composer` in `EntryResponse` / `FullEntryResponse`, `GET /api/composers`. Tests: `FieldControllerTest` (the `/api/fields` shape), entry create / update / clear / link ignoring case / unknown → 400, `FieldPlumbingTest`, `HiddenModeLeakTest` (seeded composer of only a hidden and of only a trashed entry; suggestions; residual-risk-6 test listed in `WRITE_ENDPOINT_TESTS`).
- 15.4 Search and sort: `SpecificationBuilder` EQ / NEQ / IN (name ignoring case), HAS_VALUE / IS_MISSING, sort by name (none last). Tests: `SearchControllerTest` / `SearchServiceTest`, the leak test (a hidden entry's composer finds nothing).
- 15.5 TMDB: composer candidates from the crew (`TmdbMapper`, `TmdbValues.composers`), preview and diff DTOs (normal and full shape), `differing`, `EntryRequest.tmdbComposerId` resolved and linked (TMDB person id, then name). Tests: `TmdbMapperTest` (Original Music Composer, the "Music" fallback of tv 61617, two composers of tv 100088 by episode count), `TmdbApiTest`, `TmdbDiffTest`, `TmdbAdultTest` shapes, errors (no TMDB id, not a candidate, unknown title).
- 15.6 Export and import, file version 3 (`composers`, `entry.composer`): normal / full shapes, linking on import, skipped entries. Tests: `ExportImportTest` round trip, v2 file still imports, normal export has no composer of only hidden entries, bad reference → 400.
- 15.7 Frontend: models, `services/composer.service.ts`, the `reference` widget with suggestions in the entry form, the detail rows, the query condition's value suggestions, the preview row (select of candidates → `tmdbComposerId`) and the comparison row. Specs for each; `npm test -- --watch=false` green (both builds, build check).
- 15.8 Docs and full runs: architecture.md (the REFERENCE kind, where the field checklist doesn't fit an FK, `composerVisibleTo`, export v3), CLAUDE.md's link-only list if a method was added there; full `./mvnw test` and `npm test -- --watch=false`.
- 15.9 Read-only self-review against CLAUDE.md and architecture.md (hidden mode first); findings in chat; **the user picks which to apply**; apply them, both suites green.
- 15.10 Archive (CLAUDE.md → "Archive"): this step and its checklist to the archive, future-features.md feature 2 to `archive/future-features-built.md`.

**Done when:** a composer can be taken from TMDB or set by hand, an entry points to one composer row, the search finds entries by composer, a composer of only hidden (or trashed) entries never shows in normal mode, export / import keeps composers, and all tests and the build check are green.
