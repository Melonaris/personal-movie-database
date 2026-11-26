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

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21 and 22 are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

## Step 23: Entry ranking (replaces the manual rating)
**Model:** opus, high · **Source:** [plan.md → Feature 14](plan.md#feature-14-entry-ranking-step-23), the method in [ranking-spec.md](ranking-spec.md) (read only the sections a sub-task names). Feature 14 wins over the spec where they differ.

- **23.0 (coordinator, before 23.1; needs the user's OK):** a read-only count on the real database of saved searches that use the rating, e.g. `docker exec pmdb-db psql -U <user> -d <db> -tc "select count(*) from saved_search where definition like '%\"rating\"%'"`. Nothing is started or migrated. Record the number in progress.md. If it is 0, 23.1 needs no saved-search migration.
- **23.1 Remove the manual rating** (Feature 14 → "Removing the manual rating"; Feature 1 → "Removing a field"):
  - `V10__drop_rating.sql`: delete `entry_unknown_field` rows with `field_key = 'rating'`, then the `field_definition` row, drop `entry_rating_check`, drop `entry.rating`. Never edit V3.
  - In the **same commit** (the startup check compares annotations with rows): remove `rating` from `Entry`, the `FieldStateService` accessor table, `EntryInput` (and the positional calls in `ImportMapper.toImported` and the test helper `service/Inputs.java`), `EntryRequest`, `EntryResponse`, `FullEntryResponse`, `ExportEntry`, `FullExportEntry` and `ImportEntry`. An old export's `rating` is ignored like any unknown property (test: an old file with ratings still imports). Switch the `EntryField` Javadoc example to another field.
  - If 23.0 found saved searches using `rating`: a Java Flyway migration (V10 is SQL, so this one is `V10_1`) that removes `rating` conditions from their definitions and drops a `rating` sort (the rank sort comes in 23.5). Test it against a definition with nested groups.
  - Demo `seed.json`: no ratings (same file version until 23.6).
  - Frontend: the rating row of the Check step and Add by hand, and the rating in the Preview (`tmdb-check`, `add-preview`, `entry-form` rows come from `/api/fields`); decision U8 in `utils/field-values.ts`; the rating badge of `entry-card` and `library-item`; the library's rating sort; `models/entry.model.ts`; `testing/test-fields.ts`; the specs.
  - Docs: plan.md's rating text (data model, Feature 1's example switched to a hypothetical field, U8 marked removed in step 23, the add flow, the library and card text, Test data, Build order step 7 and Verification as history); architecture.md's "Checklist: adding a new field" example.
  - **Done when:** no `rating` anywhere outside V3 and the history notes; the Tasks page has no rating task; the app starts on a database migrated from V9; full suites green.
- **23.2 Data model:** `V11__ranking.sql` (the `rank_*` columns, `round_entry`, the `round_duel` view), the entity fields (no `@EntryField`), the `RoundEntry` entity and repository. The eligible-entry query (visible through `VisibilitySpecs`, live, with a watch event or watchthrough) is a repository method taking `SessionContext`. Tests: eligibility per case (movie with or without a watch event; series with an IN_PROGRESS, ABANDONED or no watchthrough; trashed; hidden in normal mode).
- **23.3 Ranking service:** the Glicko-1 update with ties (spec 6; test vectors 1–3 as unit tests to one decimal), `pick_round` with spread, settle and `include` (spec 5, 13; tests with a seeded `Random`), `needs_rounds`, score, certainty and likely range (spec 8, 8.1; the example 1900…1100 → 9.07…0.93). Plain service code, no endpoints yet.
- **23.4 Token and endpoints** (Feature 14 → "Endpoints and hidden mode", "Closest readings"):
  - The session-bound HMAC token, with the secret `APP_RANKING_TOKEN_SECRET` (`backend/.env`, empty in `.env.example`, startup check) and a 24 h maximum age.
  - `GET /api/ranking/round`, `POST /api/ranking/rounds` (one transaction: update plus 5 rows; a second submit of the same `round_id` is the plain 400) and `GET /api/ranking/status`.
  - Normal-mode tests with hidden data seeded: a hidden entry is never picked or sent; a hidden entry below 6 rounds doesn't make `needsRounds` true; a full session's token is refused by a normal session with the same 400 as garbage.
  - `HiddenModeLeakTest` (`SAMPLE_QUERY` if needed, the POST in `WRITE_ENDPOINT_TESTS`, `residualRisk8AFullModeRoundMovesTheScoreOfAVisibleEntry`); `ArchitectureTest` green.
- **23.5 Scores in responses:**
  - `score`, `certainty` and `scoreRange` on entry, list and search responses, computed against the session's ranked eligible entries. Absent for unranked or ineligible entries; an `unranked` flag for eligible entries with 0 rounds.
  - The rank sort in the search endpoint, unranked and ineligible entries last.
  - Tests: scores differ by mode as specified; no `rank_*` values or round counts in any response.
- **23.6 Export, import and demo:** the new file version with `rounds` (normal mode exports only whole rounds of exported entries), import with replay, older versions unranked, a 400 for a round naming a missing entry, and a round-trip test. The demo seed moves to the new version with rounds (Feature 14 → "Export, import and demo"), and the demo-profile import test stays green.
- **23.7 Ranking overlay** (spec 16.2): a shared component (normal and full builds alike; no full-mode naming).
  - Random display order, title and poster only.
  - Drag and drop (Angular CDK) and click-in-order, combinable.
  - Ties in both input methods (drop onto a taken place; "same place as previous").
  - Keyboard ordering, Submit only when complete, Escape and close.
  - Progress text per caller, "Later", the break reminder every 8 rounds.
  - The service is the only `HttpClient` user. Specs for both input methods, ties and the places sent (competition numbering 1, 2, 2, 4, 5).
- **23.8 Triggers and display:**
  - Login rounds while `needsRounds` (up to 3, checked before each).
  - Rounds after an entry becomes eligible: create as Watched, the first watch event or watchthrough; 1 round or up to 6.
  - "Rank entries" in a new ⋯ menu of the library's search row, disabled below 5 eligible entries.
  - The score badge (one decimal, "Unranked", nothing for entries without watch history) in rows, cards and on the entry page, with the certainty popover (hover and tap).
  - The list refreshes after the overlay closes. Specs for each trigger.
- **23.9 Finish:** plan.md "As built (step 23): closest readings", architecture.md (where the ranking code lives, the token secret), full backend and frontend suites plus the build check, the manual check on the demo (each trigger, ties, a normal session never seeing hidden entries in a round), and a self-review of hidden mode against Feature 3 and spec section 17.

**Done when:** the manual rating and its tasks are gone; the spec's checklist (section 17) holds with Feature 14's differences; test vectors pass; every new endpoint has normal-mode tests with hidden data; all tests and the build check are green; and the demo check passed.

## Step 24: Quick actions from the library (context menu)
**Model:** opus, high · **Source:** [plan.md → Feature 15](plan.md#feature-15-quick-actions-from-the-library-step-24). Frontend only: no backend change and no new endpoint (so `HiddenModeLeakTest` needs no change).

- **24.1 Utils:** `utils/quick-actions.ts` (the menu items per state, next episode and next season, the Update progress check and its wording) with specs. The "an episode must exist" check becomes one shared `progressMiss` in `utils/watch-format.ts`, which the entry page's `progressProblem` uses too (its specs stay green).
- **24.2 Service:** `services/quick-actions.service.ts` (the calls of each action, its message and its Undo, existing endpoints only) with specs.
- **24.3 Update progress dialog:** `components/progress-dialog` (season and episode inputs prefilled, the check, Cancel and Save) with specs.
- **24.4 Library item:** the ⋮ button on rows, right-click and long-press on rows and cards (`menuRequested` output) with specs.
- **24.5 Library page:** the Material menu, the actions, the snackbar with Undo, the reload and the focus, with specs.
- **24.6 Finish:** docs (plan.md Feature 15, architecture.md, the future idea archived), the full frontend suites and the build check.

**Done when:** every item of plan.md Feature 15 works from a row's ⋮ button, a right-click and a long-press (cards: right-click and long-press only), each action reloads the library and shows its message with Undo, no "viewed N times" / "finished" text or Watched pill shows, and the full frontend suites and the build check are green.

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
