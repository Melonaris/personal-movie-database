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

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R, 12, 13, 14, 15, 16, 17, 18, 19 and 20 are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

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

## Step 21: Studio and network
**Model:** opus, high · **Source:** plan.md → Feature 12 (and the Data model, Feature 3 leak checklist, Backup & export lines naming it) · **Runs after:** step 20

- 21.1 Design in plan.md (Feature 12), this step, the progress.md checklist; the user's answers of 2026-11-24 are the approval (done by the coordinator).
- 21.2 Database and model: `V9__studio_network.sql` (`studio`, `network` with unique TMDB id, no unique name index, name length 1 to 300, CHECKs; `entry_studio`, `entry_network` with cascade / restrict and indexes; the two `field_definition` rows), entities `Studio` / `Network` (implementing `Label`), `Entry.studios` / `Entry.networks`, `LabelKind.STUDIO` / `NETWORK`, repositories (`search(ctx, ...)`, link-only `findForLinking`), `VisibilitySpecs.studioVisibleTo` / `networkVisibleTo` / hidden-from variants, `LabelSpecs` additions. Tests: migration test (CHECKs, a TMDB id stored once but names may repeat, FK restrict), `VisibilitySpecsTest` (hidden, only-hidden-entry, only-trashed-entry, unused), `ArchitectureTest` green (link-only rule extended; CLAUDE.md's list names the two new `findForLinking`).
- 21.3 Fields and API: `studio` (ALL) / `network` (SERIES) registered by hand like `genre`, field states, `EntryRequest.studios` / `networks` / `tmdbStudioIds` / `tmdbNetworkIds`, linking in `LabelService` (genre rules), responses, `GET /api/studios` / `GET /api/networks`, `PATCH /api/studios/{id}` / `PATCH /api/networks/{id}` (full only). Tests: `FieldControllerTest`, create / update / replace / clear / link ignoring case / unknown → 400 / network on a movie → 400, normal-mode edits keep hidden links, `FieldPlumbingTest`, `HiddenModeLeakTest` (seeded hidden studio and network, ones only on a hidden and only on a trashed entry; suggestions; `FULL_ONLY_ENDPOINTS`; residual-risk tests in `WRITE_ENDPOINT_TESTS`).
- 21.4 Search: `studio` / `network` with the genre's operators. Tests: search tests, the leak test (a hidden studio or one of only hidden entries matches nothing).
- 21.5 TMDB: `production_companies` (movies, series) and `networks` (series) in the TMDB records, `TmdbMapper` (order, one per id, clean-up), `TmdbValues.studios` / `networks`, preview and diff DTOs (normal and full shape; hidden ones left out in normal mode), `differing`, `tmdbStudioIds` / `tmdbNetworkIds` resolved and linked by TMDB id. Check the fixtures first (several companies; a series with a network). Tests: `TmdbMapperTest`, `TmdbApiTest`, `TmdbDiffTest`, `TmdbAdultTest` shapes, errors (no TMDB id, not a candidate, unknown title), a hidden studio left out of the normal preview and linked silently (residual risks 1 and 4).
- 21.6 Export and import, file version 6: normal / full shapes, linking on import like genres, skipped entries. Tests: `ExportImportTest` round trip, a v5 file still imports, normal export has no hidden studio and none only hidden entries carry, `networks` on a movie → 400.
- 21.7 Demo seed: `seed.json` to version 6 (plan.md Feature 12 → "Export and import"); the demo coverage test extended. `./mvnw test -Pdemo` green.
- 21.8 Frontend: models, the label suggestions for the two new kinds, the form inputs, the detail rows with library links (`adv` filter), the query builder values, the Check rows (checkboxes, only the first ticked → `tmdbStudioIds` / `tmdbNetworkIds`; switched off → names), the comparison rows, the preview summary, the full-mode hide toggle and icon in the `.full` files where the genres' are. Specs for each (incl. "three candidates → only the first ticked", "none → empty row", the link's URL); `npm test -- --watch=false` green (both builds, build check, the demo builds).
- 21.9 Docs and full runs: architecture.md (the two label kinds, visibility specs, link-only list, export v6, field checklist note), CLAUDE.md's link-only list; full `./mvnw test`, `./mvnw test -Pdemo` and `npm test -- --watch=false`.
- 21.10 Read-only review of the whole feature (backend and frontend) against CLAUDE.md, plan.md and architecture.md, hidden mode first, by a separate subagent (opus, high); findings in `docs/review-2026-11-24-studio.md` in waves; **the user picks which to apply**; apply them, all suites green.
- 21.11 Manual check on the demo (CLAUDE.md → "Commands"): studios and networks in normal and full mode, hide one in full mode (the "Hidden" toggle beside its chip on the detail page, review R113; normal mode then no longer shows it), the detail-page link filters the library; stop and remove the demo services, real services unchanged.
- 21.12 Archive (CLAUDE.md → "Archive"): this step and its checklist, the review file, future-features.md feature 5 to `archive/future-features-built.md`.

**Done when:** an entry's studios (and a series' networks) can be taken from TMDB (only the first pre-ticked) or set by hand, hidden in full mode, searched and browsed from the detail page; a hidden studio or one of only hidden (or trashed) entries never shows in normal mode; export / import and the demo seed keep them; all tests and the build check are green; the review's approved findings are applied.
