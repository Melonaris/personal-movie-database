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
| 30 | Shorts on an entry (planned) | opus | high |

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R and 12 to 27, and of 28.1 to 28.13, are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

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

## Step 30: Shorts on an entry
**Model:** opus, high (one subagent for the whole step) · **Design:** [plan.md](plan.md) → Feature 22 · **Runs after:** step 29

**Before the subagent starts (coordinator):** (1) D1 to D8 of Feature 22 are answered (2026-11-29), nothing to ask; (2) ask the user for two real YouTube Shorts links and two public Instagram Reel links, for 30.1, the demo seed and the manual check. Put both answers in the brief. Branch `feature/shorts` from main.

Test videos from the user (2026-11-29): `https://www.youtube.com/shorts/xizCjjwdhIw`, `https://www.youtube.com/shorts/auQMz7wBCM0`, `https://www.instagram.com/reel/DHYnmSYppVC`, `https://www.instagram.com/reel/DAZrdwpMEiv`. The user then asked (same day) to implement, test and commit on main: the coordinator merges `feature/shorts` into main after verifying it.

**Read first (subagent):** plan.md Feature 22, Feature 7 (links, overlay, security headers) and Feature 3's leak checklist; architecture.md "Hidden filtering", "Export and import", "Trailer (step 16)", "Closing dialogs", "Normal and full build", "Demo build"; this step.

**Rules for this step:** no third-party script is loaded; no new frame origin beyond `www.instagram.com`; no full-mode or demo-only UI; no new property on entry responses; Dailymotion is no short. Run only the affected tests per sub-task; the full suites in 30.9.

- **30.1 Prove the embeds** (throwaway page in the scratchpad, served from localhost, not committed). YouTube nocookie frame with `enablejsapi=1`: play, pause, mute, ended and progress through `postMessage` without YouTube's script. Instagram `/p/<code>/embed/`: loads in a sandboxed frame, plays on click, which origins it navigates to, whether it fits 253 px or needs scaling. Cookies (D7): which of `credentialless` and, for Instagram, no `allow-same-origin` each player still plays with. Where the source button would cover a player's own buttons. Record the message format and findings in progress.md; commit `step 30.1: embed findings`. **If either fails, or cannot be checked in the browser available, stop and ask the user** before building on it.
- **30.2 Rule and database:** `service/ShortLinks` with `ShortLinksTest` (`SHARED_CASES`), `V16__entry_short.sql`, `model/entity/EntryShort`, `repository/EntryShortRepository` (every read and delete takes `SessionContext`). Commit `step 30.2: short links and table`.
- **30.3 Service and endpoints:** `ShortService`, `ShortController`, `controller/dto/shorts/`, the mapper; the oEmbed title client with its properties record and WireMock tests (failure, timeout, budget); add, order and remove; validation (20 at most) and ordering tests; normal-mode tests with a hidden entry, `WRITE_ENDPOINT_TESTS`; trash restore and permanent delete. Commit `step 30.3: shorts endpoints`.
- **30.4 Security headers and export / import:** the frame origins (neutral name, `SecurityHeadersTest`); file version 10, import checks, round trip, normal-mode export test. Commit `step 30.4: shorts in headers and export`.
- **30.5 Frontend base and button:** `models/short.model.ts`, `services/short.service.ts`, `utils/short-link.ts` (mirrors 30.2, same shared cases), embed URLs and origins (a spec checks them against the CSP list), the button in `entry-hero` (output only; `DetailPage` loads the list and opens the dialog). Commit `step 30.5: shorts button`.
- **30.6 Dialog and player:** `dialogs/shorts/`, `components/shorts-player/`, pure utils for the player messages and for what plays next; side buttons, the source button, the cookie settings from 30.1, keys, progress, Instagram's disabled buttons, closing, small screens. Specs include messages from a wrong origin or frame being ignored. Commit `step 30.6: shorts player`.
- **30.7 The list:** `components/shorts-list/` (inputs and outputs only): bar, handle, drag and keys, remembered height (a util like `view-storage`), rows, moves, remove with its confirmation, add, the limit of 20, empty state. Commit `step 30.7: shorts list`.
- **30.8 Demo seed:** version 10; a visible entry with several shorts of both sites, a hidden and a trashed entry with some; `DemoSeedCoverageTest`; the brief's links (else well-formed placeholders, noted). `./mvnw -q test -Pdemo -Dtest='Demo*Test'`. Commit `step 30.8: shorts in the demo`.
- **30.9 Docs, full suites, manual check, archive:** plan.md (Feature 22 "As built"; Feature 7 security headers, data model, Backup & export, Trash), architecture.md (a "Shorts (step 30)" section, "the only component that embeds"); full suites and all builds; the demo at desktop width and 375 px with the real links in both modes; move this step to the archive. Commit `step 30.9: docs, checks, archive`.

**Done when:** links of both sites can be added (one or several at once, 20 per entry at most), reordered and removed (after a confirmation) in both modes, and the order survives a reload; the source button opens the video at its source; cookies are allowed only for a player that needs them; the dialog behaves as Feature 22 says, YouTube videos advance by themselves and Instagram's are paged by hand; the list opens at half height the first time and at the last height afterwards; normal mode gets only 404 for a hidden entry's shorts; export and import round-trip them as version 10; the CSP frames exactly two origins (YouTube no-cookie and Instagram; since step 29.7 there is no Dailymotion frame); all suites and the build check are green.
