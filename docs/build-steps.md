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

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R, 12, 13, 14, 15 and 16 are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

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

## Step 17: UI rework (one library page, slimmer navigation)
**Model:** sonnet, high · **Runs after:** step 16 · **Design:** plan.md → Feature 8 (decisions U1–U4)

Mainly frontend. The one backend change is 17.2. Each sub-task leaves a working app; specs are written with each sub-task, in both spec variants where a slot is involved.

- 17.1 Design in plan.md (Feature 8), this step, the checklist; **the user approves it** before any code.
- 17.2 Backend: the search's sort-only keys `createdAt`, `updatedAt`, `watchStarted` (`@Formula` on `Entry`: the start day of the IN_PROGRESS watchthrough; nulls last in both directions), accepted by `SearchService.checkSort`, not in `/api/fields`, not filterable (a condition on them is the usual 400). Tests: each order, ties fall back to title then id, an unknown key still 400, and a normal-mode test with hidden data seeded (a hidden series being watched is neither listed nor counted under `watchStarted`). `ArchitectureTest` green.
- 17.3 `utils/library-query.ts` (pure): the library state (title, quick filter, type, sort, page, size, advanced group, panel, add) ↔ URL query parameters, and state → `SearchRequest` (the advanced group first, then the fixed conditions; the request paths of the advanced conditions under `filter.children[0]`). Specs: URL round trip, defaults, unreadable parameters ignored, every combination maps to the right conditions.
- 17.4 The library page loads through the search endpoint from the URL state: title input (debounced, history replaced while typing), quick filters without "Status needs input", type, the sort select (presets + field sorts with direction, Recently started the default for Currently watching), paging. `list-options` (stand-in and full file) emits filter conditions instead of list parameters (same API otherwise). Specs: combined filters, the last request wins, URL round trip via the router, both variants for list-options.
- 17.5 Progress line (from `GET /api/continue-watching`, matched by entry id) and the "Needs input" badge (from `fieldStates` and `needsInput`). Specs incl. an entry without a running watchthrough and one with only non-task MISSING fields.
- 17.6 Advanced panel: the query builder and saved searches inline (reuse `app-query-group`, `app-saved-searches`), "Advanced · n" and Clear, condition errors under their rows, saved searches load / save / delete. Then delete `pages/search/` and its spec (its cases move to the library spec).
- 17.7 Add dialog: `+ Add` opens the add flow in a Material dialog (`pages/add/AddPage` becomes the dialog's content, no longer routed: it calls services, so it can't be a component; closest reading, noted in architecture.md), full screen at phone width; save / open existing / cancel as plan.md says; `add=1` in the URL. Specs: open, cancel keeps the library state, save navigates to the entry.
- 17.8 Remove the Continue watching page and its spec (route kept as a redirect in 17.10).
- 17.9 Top bar: Library · Tasks (badge, refreshed after navigation) · More (`mat-menu`: Trash, Export, Import with icons; hover and click / tap; keyboard; highlighted on its routes) · Logout. Specs: the menu by hover, click and keyboard (Enter, arrows, Escape returns focus), the badge (hidden at 0, the count from `/api/tasks`), the active highlight. Backend leak check: `HiddenModeLeakTest` already covers `GET /api/tasks`; add an assertion that `total` in normal mode excludes a hidden entry with open tasks if none exists.
- 17.10 Old routes `/search`, `/continue`, `/add` as redirects (query parameters kept), link fixes (Import "Open tasks" stays `/tasks`; any link to the removed pages; the Currently watching empty text). Specs for the redirects.
- 17.11 Phone layout (375 px): the search row wraps, quick filters scroll sideways, the bar and More menu fit, the dialog is full screen.
- 17.12 Docs as built (architecture.md frontend lists and "Normal and full build", plan.md "As built (step 17)" with closest readings, Key files), full suites (`./mvnw test`, `npm test -- --watch=false`: both variants, both builds, the build check), manual check on a throwaway run (`spring-boot:test-run` + `ng serve` and `start:full`), desktop and 375 px, normal and full build: every former page reachable, no feature lost.
- 17.13 Review: a full read-only review of the changed frontend and backend code against CLAUDE.md, plan.md and architecture.md, incl. accessibility of the menu and the search row; findings in `docs/review-<date>-ui-rework.md`, grouped into waves with model and effort like step 11. **Stop and ask the user** which to apply.
- 17.14 Apply the approved waves (one subagent per wave, commits `review R<n>: <what>`, both suites green after each wave).
- 17.15 Archive: step 17 → `archive/build-steps-done.md`, its checklist and the session notes → `archive/progress-archive.md`, the review file → `archive/`, the prompt → `archive/prompts/`.

**Done when:** the top bar shows only Library, Tasks (with badge), More and Logout; the library page does title search, advanced search with saved searches, quick filters (without "Status needs input"), type, sort and adding; the progress of currently watched series shows in the list; Trash, Export and Import are reachable through More with mouse, touch and keyboard; `/search`, `/continue` and `/add` lead to the right view; all tests and the build check are green; the manual check passes; and the review's approved findings are applied.
