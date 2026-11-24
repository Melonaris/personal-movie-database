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

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R, 12, 13, 14, 15, 16, 17, 18, 19, 20 and 21 are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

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

## Step 22: Actors page
**Model:** opus, high · **Source:** plan.md → Feature 13 (and Feature 8's top bar line naming it) · **Runs after:** step 21

- 22.1 Design in plan.md (Feature 13), this step, the progress.md checklist; the user's answers and the approved prototype of 2026-11-25 are the approval (done by the coordinator).
- 22.2 Backend: `GET /api/people/browse` (`PersonController.browse`, `PersonService.browse`, a query record in `model/`, the response DTOs `{person, entryCount, latest?}` and the full one with `hasHiddenEntries` in `controller/dto/cast/` as a `PageResponse`, the full-mode `hidden=true` filter: hidden actors or actors with a hidden entry, ignored in normal mode), the repository fragment `PersonAggregates` / `PersonAggregatesImpl` (Criteria with `VisibilitySpecs`: the page with counts and the total, then the page's visible live entries for `latest`). Tests (a new `PersonBrowseTest`): both sorts with ties, `q` ignoring case, `noPicture`, paging and the size clamp, several roles on one entry count once, `latest` in the person page's order, an unknown `sort` → 400, full mode counts hidden entries and lists hidden actors, `hasHiddenEntries` for a hidden-only, a mixed and a visible-only actor, `hidden=true` alone and with `noPicture`; `HiddenModeLeakTest` (`SAMPLE_QUERY` entries; the seed's hidden, only-on-hidden and only-in-trash actors never listed; counts and `latest` from visible entries only; no `hasHiddenEntries` / `hidden` in a normal answer; `hidden=true` changes nothing in normal mode); `ArchitectureTest` green.
- 22.3 Frontend page: route `/people` (`pages/people/`), the top-bar link Actors, `PersonService.browse`, the model, `utils/people-query.ts` (state ⇄ URL, like `utils/library-query.ts`; view in `localStorage` `pmdb.actors-view`), search (debounced, clear, highlight), sort control, No picture yet chip, list / card switch, rows and cards (a `components/person-item/` with inputs and outputs only; the name cut with "…" and the full-name tooltip only when cut), the count live region, empty states, the paginator, the fade. Specs for each (URL round trip, defaults not written, page reset on search / sort / filter, the empty texts, "1 entry" / "12 entries", the latest line); `npm run test:quick` green.
- 22.4 Context menu and picture dialog: the editor part of `components/person-picture` into its own component (used by person-picture and the dialog; the person page behaves exactly as before), the `mat-menu` opened by right-click, long-press, the ⋮ button and the menu key / Shift+F10, the Material dialog, the snack bar with Undo, the slide-out under No picture yet, focus return. The full-build slot `components/person-menu-options/` (`.full` with the Hidden checkbox item; stand-in renders nothing) through `services/person-options.service`, and the full-build slots `components/person-mark/` (amber eye "Hidden" / "Hidden, has hidden entries", muted eye "Has hidden entries") and `components/people-list-options/` (the Only hidden chip, combinable with No picture yet, `hidden=1` in the URL, its count and empty texts), all added to `fileReplacements` of `full` and `full-demo`. No "Open actor" menu item. Specs (menu items with and without a picture, Use TMDB photo / own URL / Keep empty / Cancel, the URL error, Undo for set and remove, the row leaving the filtered list, the full slots in the full variant only: each mark and tooltip, the mark kept visible beside a cut name, Only hidden alone and with No picture yet); `npm test -- --watch=false` green (both builds, build check, the demo builds).
- 22.5 Docs and full runs: architecture.md (an "Actors page (step 22)" section: the endpoint and the aggregates fragment, the picture editor component, the new slot in "Normal and full build"), anything in plan.md's Feature 13 that the build read differently under an "As built (step 22)" heading; full `./mvnw test`, `./mvnw test -Pdemo` and `npm test -- --watch=false`.
- 22.6 Read-only review of the whole feature (backend and frontend) against CLAUDE.md, plan.md and architecture.md, hidden mode first, by a separate subagent (opus, high); findings in `review-<date>-actors-page.md` in waves; **the user picks which to apply**; apply them, all suites green.
- 22.7 Manual check on the demo (CLAUDE.md → "Commands"): the page in normal and full mode (counts, a hidden actor and one only on hidden entries absent in normal mode), search, both sorts, No picture yet, paging, list and cards, set a picture by TMDB photo and by URL from the context menu, Undo, remove, hide an actor from the menu in full mode, the amber and muted marks and Only hidden (with and without No picture yet), a long name's tooltip, an entry opened from the person page; stop and remove the demo services, real services unchanged.
- 22.8 Archive (CLAUDE.md → "Archive"): this step and its checklist, the review file, future-features.md feature 6 to `archive/future-features-built.md`.

**Done when:** `/people` lists the actors the session can see with their entry count and newest entry, searchable, sortable by name and by entry count, filterable to those without a picture (full build also to the hidden ones and those with hidden entries, each marked), in list or card view with paging; a picture can be set, changed or removed from the context menu (with Undo) using the existing picture rules; normal mode never lists or counts anything reachable only through hidden or trashed entries; all tests and the build check are green; the review's approved findings are applied.
