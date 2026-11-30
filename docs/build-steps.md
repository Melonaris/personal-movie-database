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
| 28 | Collections (built and self-reviewed; branch not merged) | per sub-task: opus for the data model, hidden mode, export and the add wizard; sonnet for the pattern-following pages and the demo; fable or opus for the self-review | per sub-task |
| 29 | Trailers from Dailymotion (done) | sonnet | high |
| 30 | Shorts on an entry (done) | opus | high |
| 31 | Actors with several roles on one entry (done) | sonnet | high |
| 32 | Rebuild the ranking after a permanent delete (built; branch not merged) | opus | high |
| 33 | Similar media tab on the entry page (done; branch not merged) | opus | high |
| 34 | TMDB keywords as suggested tags (branch `feature/tmdb-keywords`) | opus | high |

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R and 12 to 27, of 28.1 to 28.13 and of steps 29 to 33 are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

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

## Step 28: Collections (done: 28.1 to 28.14)
All sub-tasks and the step's "Done when" are in [archive/build-steps-done.md](archive/build-steps-done.md) → "Step 28: Collections"; the source is [plan.md](plan.md) → Feature 20 (as built). Open: the user's manual review list (progress.md → "Review notes → Step 28") and the merge.

## Step 29: Trailers from Dailymotion (done: 29.1 to 29.6)
All sub-tasks and the step's "Done when" are in [archive/build-steps-done.md](archive/build-steps-done.md) → "Step 29: Trailers from Dailymotion"; the source is [plan.md](plan.md) → Feature 7 and Feature 21 (as built). Open: two real Dailymotion trailer ids for the demo seed (the two in `seed.json` are placeholders) and the merge.

## Step 30: Shorts on an entry (done: 30.1 to 30.11)
All sub-tasks and the step's "Done when" are in [archive/build-steps-done.md](archive/build-steps-done.md) → "Step 30: Shorts on an entry"; the source is [plan.md](plan.md) → Feature 22 (with "As built (step 30)"). Merged into main (2026-11-29); open: the user's check of dragging the list (the source button was removed in 30.12). Follow-ups from branch `feature/remove-instagram`, merged into main (the user's requests, 2026-11-29, no description of their own beyond plan.md and progress.md): 30.10 removes Instagram Reels (YouTube only, V17), 30.11 makes YouTube's player as plain as its parameters allow. On branch `feature/shorts-buttons` (the user's requests, 2026-11-29): 30.12 removes the source button and polishes the hero's Trailer and shorts buttons (+ Short / Shorts with YouTube's Shorts symbol, no count).

## Step 31: Actors with several roles on one entry (done: 31.1 to 31.4)
All sub-tasks and the step's "Done when" are in [archive/build-steps-done.md](archive/build-steps-done.md) → "Step 31: Actors with several roles on one entry"; the source is [plan.md](plan.md) → Feature 23 (as built). Merged into main (2026-11-29).

## Step 32: Rebuild the ranking after a permanent delete (done: 32.1 to 32.4)
All sub-tasks and the step's "Done when" are in [archive/build-steps-done.md](archive/build-steps-done.md) → "Step 32: Rebuild the ranking after a permanent delete"; the source is [plan.md](plan.md) → Feature 14 "Permanent delete and the rounds". Built as step 30 (commits `step 30.1` to `30.4`), renumbered at the merge of main's steps 30 and 31 into the branch (export file version 11). Open: merging branch `feature/ranking-delete-rebuild` into main.

## Step 33: Similar media tab on the entry page (done: 33.1 to 33.5)
All sub-tasks and the step's "Done when" are in [archive/build-steps-done.md](archive/build-steps-done.md) → "Step 33: Similar media tab on the entry page"; the source is [plan.md](plan.md) → Feature 24 (and Feature 18 "Tabs"). Built on branch `feature/similar-media` (cut from main at 672bb13), merged into main (2026-11-30), never pushed.

## Step 34: TMDB keywords as suggested tags
**Model:** opus, high · **Source:** [plan.md](plan.md) → Feature 25 · **Branch:** `feature/tmdb-keywords` (worktree `.claude/worktrees/tmdb-keywords`, cut from main at fa15bb8) · No migration, no export change.

- 34.1 **Docs:** plan.md Feature 25 (decisions, source, preview and comparison screen, `addTags`, hidden mode), the Feature 4 add flow and comparison screen bullets, the build order; this step; progress.md.
- 34.2 **Backend: reading the keywords.** `TmdbClient` appends `keywords` to both details requests; `model/tmdb/TmdbKeywords` (a movie's `keywords`, a series' `results`) on `TmdbMovie` / `TmdbSeries`; `TmdbMapper.keywords` (TMDB's order, no id or name dropped, one per id and per name ignoring case); `TmdbValues.keywords` (no field; empty on the diff sides); `TmdbKeywordDto` on both preview shapes; `TmdbDiff.keywords` without the ones the entry carries as a tag the session sees. Fixtures: every details stub matches the new `append_to_response`, `TmdbFixtureRecorder` asks for it and derives the keyword edge cases; mapper, preview and diff tests (both modes, a hidden tag seeded).
- 34.3 **Backend: saving.** `EntryRequest.addTags` (at most 500 names, none blank) → `EntryInput.addTags` (the two positional constructor calls) → `LabelService` links each name by the tags' rule after `tags`; `EntryService` touches `updatedAt` for it. Tests in both modes with hidden tags seeded (no hidden link touched, no error, the response shows no hidden tag); `HiddenModeLeakTest` and `ArchitectureTest` stay green.
- 34.4 **Frontend.** `models` (`TmdbKeyword`, `TmdbValues.keywords`, `TmdbDiff.keywords`, `EntryRequest.addTags`); `utils/keyword-ticks.ts` (`KEYWORDS_SHOWN = 15`, the first ticked, toggling, names in TMDB's order, `sendKeywords`); `components/keyword-chips` (inputs and outputs only: the chips as toggle buttons, "Show N more"); the Check step's Keywords row and the comparison screen's Keywords section send the ticked ones as `addTags`. Specs: the util, the component (chips, show more), the Check step's and the comparison screen's payload.
- 34.5 **Wrap-up:** architecture.md (TMDB keywords section, the `EntryRequest` list, the frontend lists), plan.md "As built" readings, full suites (`./mvnw test`, `-Pdemo`, `npm test -- --watch=false`), archive this description.

**Done when:** the preview and the comparison screen carry the keywords, the Check step and the comparison screen offer them as chips (15 ticked, the rest behind Show more unticked), a save links exactly the ticked ones as tags in both modes without touching or revealing hidden tags, and all suites are green.
