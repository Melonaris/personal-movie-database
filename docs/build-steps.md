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
| 29 | Trailers from Dailymotion (planned) | sonnet | high |
| 30 | Actors with several roles on one entry (planned) | sonnet | high |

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

## Step 29: Trailers from Dailymotion
**Model:** sonnet, high (one subagent for the whole step) · **Design:** [plan.md](plan.md) → Feature 21 (it extends Feature 7) · **Runs after:** step 28

**Before the subagent starts (coordinator):** (1) the user confirms decisions D1 to D6 of Feature 21 (or changes them in plan.md first); (2) ask the user for two real Dailymotion trailer links for the demo seed and the manual check (optional; without them 29.5 uses well-formed ids and says so). Put both answers in the brief.

**Read first (subagent):** plan.md Feature 7 and Feature 21 only; architecture.md "Trailer (step 16)" and the field checklist's step 7 note; this step. Files that hold the rule today: `backend/.../service/TrailerLinks.java`, `frontend/src/app/utils/trailer-link.ts`, and their tests `TrailerLinksTest` / `trailer-link.spec.ts` (their `SHARED_CASES` lists are the contract between both sides: **change both together, same order, same cases**).

**Rules for this step:** no new endpoint, no new column, no new DTO property, no export version bump, no change to the TMDB pick, no layout change. "Key" keeps meaning the stored trailer value (now of either site); only `isYouTubeKey` (backend) means YouTube-only. Run only the affected tests per sub-task; the full suites in 29.6.

- **29.1 Backend rule and database.**
  - `TrailerLinks`: add the Dailymotion id pattern (`[xk][A-Za-z0-9]{3,19}`), the stored form (`dailymotion:` + id), the hosts (`dailymotion.com`, `www.dailymotion.com`, `m.dailymotion.com`, `dai.ly`, `geo.dailymotion.com`) and their paths exactly as plan.md Feature 21 "Accepted input" lists them, in its order (the stored-form check before `LINK`). Keep the style: plain `Pattern`s, no `java.net.URI`. `key(raw)` returns `dailymotion:<id>` for a Dailymotion input. `isKey(s)` accepts both stored forms; new `isYouTubeKey(s)` (the old `isKey` body). `MESSAGE` = "must be a YouTube or Dailymotion video link". Update the class javadoc.
  - `TmdbMapper.trailer` uses `TrailerLinks.isYouTubeKey` (TMDB stays YouTube-only, D2).
  - `V15__trailer_dailymotion.sql`: drop and re-add `entry_trailer_key_check` with the pattern from Feature 21 "The value"; header comment like V7's.
  - Javadoc only: `Entry.trailer`, `FieldType.TRAILER`, `EntryRequest.trailer` (say "a YouTube or Dailymotion link, or a stored key").
  - Tests: `TrailerLinksTest.SHARED_CASES` gets the Dailymotion accepted cases (at least one per host and path form, the slug form, `/embed/video/`, both `geo` paths with extra query parameters, a `k` id, the stored form, mixed-case host, trailing `/`, `#fragment`, `http://` and no scheme) and every rejected input listed in Feature 21; the existing YouTube cases stay. A plain unit test that `isYouTubeKey` rejects `dailymotion:x8abc12` and `isKey` accepts it. `TrailerTest`: create with a Dailymotion link → `trailer` is `dailymotion:<id>`; PATCH YouTube → Dailymotion → YouTube → clear; a rejected Dailymotion link is 400 `trailer` with the new message and changes nothing; the database `CHECK` accepts `dailymotion:x8abc12` and rejects `dailymotion:a8abc12`, `Dailymotion:x8abc12`, `vimeo:123456` by a direct JDBC update. `TmdbMapperTest`: a video with `site` "Dailymotion" (or any non-YouTube site) is never picked. Update every test that asserts the old message (grep `"must be a YouTube video link"` and `"Trailer must be a YouTube video link"`, e.g. `ExportImportTest`, `EntryRequestValidationTest`). Run `TrailerLinksTest`, `TrailerTest`, `TmdbMapperTest`, `ExportImportTest`, `FieldPlumbingTest`, `ArchitectureTest`. Commit `step 29.1: Dailymotion trailer links in the backend, V15`.
- **29.2 Security headers.** `SecurityConfig`: `TRAILER_FRAME_ORIGIN` becomes `TRAILER_FRAME_ORIGINS` (`https://www.youtube-nocookie.com`, `https://geo.dailymotion.com`, in this order), joined into `frame-src`; javadoc and the comment at the header setup name both. `SecurityHeadersTest`: the expected CSP string and `frameSrc` `containsExactly("frame-src", "https://www.youtube-nocookie.com", "https://geo.dailymotion.com")`; rename the test method to say "trailer embed origins". Commit `step 29.2: frame-src allows the Dailymotion player`.
- **29.3 Export and import.** No code change expected (the import goes through the field rule). Tests in `ExportImportTest`: the round trip keeps a `dailymotion:<id>` trailer (add one to a seeded entry that has no trailer yet, not to Heat, whose YouTube key other assertions use); a Dailymotion link in an import file is stored as `dailymotion:<id>`; a bad Dailymotion link rejects the import with `entries[n].trailer` "Trailer must be a YouTube or Dailymotion video link"; the version stays 9. Commit `step 29.3: export and import keep Dailymotion trailers`.
- **29.4 Frontend rule, URLs, overlay.**
  - `utils/trailer-link.ts`: mirror 29.1 step by step (same patterns, same order); `isTrailerKey` accepts both stored forms; new `trailerSite(key)`; `watchUrl` and `embedUrl` per site (Feature 21 "URLs the app builds"); `TRAILER_EMBED_ORIGIN` → `TRAILER_EMBED_ORIGINS`; `TRAILER_LINK_ERROR` = "Not a YouTube or Dailymotion video link"; update the file's doc comments.
  - `components/trailer-dialog`: no logic change (it already uses `embedUrl`); update its doc comment (two origins). `services/trailer.service.ts`: doc comment only.
  - `components/trailer-input`: the hint "A YouTube or Dailymotion link"; doc comment. `utils/field-format.ts`: comments only (it goes through the util).
  - `models/entry.model.ts`, `models/tmdb.model.ts`, `models/field.model.ts`, `components/entry-card`: comments that say "YouTube key" → "trailer key (YouTube or Dailymotion)"; `tmdb.model.ts`'s TMDB side stays "YouTube".
  - Specs: `trailer-link.spec.ts` `SHARED_CASES` = exactly the backend's new list (same order); `trailerSite`; `watchUrl` → `trailerKey` round trip for both sites; `embedUrl` for both sites and that each starts with one of `TRAILER_EMBED_ORIGINS`; `embedUrl` still throws for `x8abc12`, `dailymotion:` and a URL. `trailer-dialog.component.spec.ts`: the iframe `src` for a Dailymotion key is `https://geo.dailymotion.com/player.html?video=<id>`, and closing removes the iframe. `trailer.service` spec (create one if there is none): opens for a Dailymotion key, opens nothing for `x8abc12`. `field-format.spec.ts`: `parseInput` of a Dailymotion link → KNOWN `dailymotion:<id>`; `inputText` / `formatFieldValue` of a stored Dailymotion key → its watch link; `validateFieldValue` message. `trailer-input.component.spec.ts`: a Dailymotion link enables Preview and emits the stored key; the new error and hint texts. Fix every spec that asserted the old texts (grep `Not a YouTube video link`, `A YouTube link`).
  - Run the touched specs with `npm run test:quick -- --include <spec>` (and `test:quick:full` for any spec that has a full variant). Commit `step 29.4: Dailymotion trailers in the frontend rule and the overlay`.
- **29.5 Screens and demo.**
  - Specs (no code change expected; if one fails, fix the code, not the expectation): `entry-hero` shows the Trailer button for a `dailymotion:` trailer and emits it; `detail.page` opens `TrailerService` with it; `tmdb-diff` shows the entry's Dailymotion trailer as its Dailymotion watch link and both Preview buttons emit their keys; `entry-form` edit form shows a stored Dailymotion trailer as its watch link and saves the key of a typed Dailymotion link; `tmdb-check` accepts a Dailymotion link as the own value with the switch off.
  - Demo seed (`backend/src/demo/resources/demo/seed.json`): two entries that have a YouTube trailer get a Dailymotion one (one normal, one hidden; the ids from the brief, else well-formed ones, noted). `DemoSeedCoverageTest`: a visible live entry has a trailer starting with `dailymotion:`; the "about half" range still holds. Run `./mvnw -q test -Pdemo -Dtest='Demo*Test'`. Commit `step 29.5: screen specs and the demo seed's Dailymotion trailers`.
- **29.6 Docs, full suites, manual check, archive.**
  - Docs as built: plan.md Feature 7 describes both sites (the field, accepted forms, URLs, security headers, screens; keep its YouTube details), Feature 21 is cut down to its decisions and an "As built (step 29): closest readings" list (Status line: built), the Build order entry 29 says built; architecture.md "Trailer (step 16)" names the Dailymotion form, `isYouTubeKey`, `trailerSite`, `TRAILER_EMBED_ORIGINS` and the two frame origins (also its "every response carries the security headers" sentence if it names one origin); future-features.md's "L, Trailers from other sites" line and the "Still to do … trailers are accepted and picked only from YouTube" phrase → `archive/future-features-built.md` (Dailymotion built; other sites still open: say so in one line in future-features.md if the item stays for them).
  - Full suites: `./mvnw test` in `backend/`, `./mvnw -q test -Pdemo -Dtest='Demo*Test'`, `npm test -- --watch=false` in `frontend/` (all spec variants, all builds, the build check). All green.
  - Manual check on the demo (CLAUDE.md → Commands: `docker compose --profile demo up -d --build db-demo app-demo`, 127.0.0.1:8081; never the real `app` / `pmdb-db`), in the built-in browser if it allows the address, else through `curl` for the headers and a note that the user must click through: the entry page's Trailer button of the Dailymotion entry opens the overlay and the player loads (plays after one click on play at most); the YouTube trailer still plays; closing stops both; the console shows **no CSP violation** (if it does, stop: plan.md Feature 21 "Security headers"); the response's `Content-Security-Policy` has both frame sources; the edit form shows the Dailymotion watch link and Preview plays a typed Dailymotion link. Then `docker compose rm -sf app-demo db-demo` and check `docker compose ps` shows the real services unchanged.
  - Archive per CLAUDE.md: this step's description → `archive/build-steps-done.md` (a one-line pointer stays), its checklist → `archive/progress-archive.md` when the next step starts.
  - Commit `step 29.6: docs as built, full suites, demo check`.

**Done when:** a Dailymotion link (any form in Feature 21) can be saved as a trailer by hand, in the form, the Check step, Add by hand and the import, and is stored as `dailymotion:<id>`; the entry page's Trailer button plays it in the same overlay as a YouTube trailer, from `geo.dailymotion.com` only; YouTube trailers and TMDB's pick behave exactly as before; the CSP frames exactly the two origins; the shared cases are identical on both sides; all suites and the build check are green.

## Step 30: Actors with several roles on one entry
**Model:** sonnet, high (one subagent for the whole step) · **Design:** [plan.md](plan.md) → Feature 22 (it changes the entry page part of Feature 5) · **Branch:** `feature/multi-role-cast` (its own worktree) · **Independent of step 29**

**Before the subagent starts (coordinator):** (1) main's checkout had uncommitted changes in `cast-list`, `entry-hero`, `tab-strip`, `detail.page` and `quick-actions` when this step was planned (2026-11-28); the user commits them on main, then this branch is rebased onto main, so the step builds on the cast list as it is then. Don't start while those changes are only in main's working tree. (2) The user confirms decisions D1 to D5 of Feature 22 (or changes them in plan.md first).

**Read first (subagent):** plan.md Feature 5 "Entry page" and Feature 22 only; this step. Files: `components/cast-list/` (all four), `utils/cast.ts` and its spec, `pages/detail/detail.page.spec.ts` (its cast tests).

**Rules for this step:** frontend only (30.3 may touch the demo seed and its test); no change to `cast-list`'s inputs and outputs, to `detail.page`, to the cast service or to any endpoint. Run only the affected specs per sub-task; the full suites in 30.4.

- **30.1 Grouping helper.** `utils/cast.ts`: `CastActorGroup` and `groupRolesByActor` (plan.md Feature 22 D2). Spec: an empty list; single roles stay in order; two roles of one actor become one group at the first role's place, also when another actor's role sits between them; roles inside a group keep their order; an actor without TMDB id and one with the same name but another `id` stay apart (grouping is by `person.id` only). Commit `step 30.1: group the cast's roles by actor`.
- **30.2 Cast list.** `cast-list.component.*`: loop over the groups; a single-role group renders today's row unchanged (D3); a group of two or more renders the stacked layout (Feature 22 "Layout"): picture once, name and badge once, "· N roles", one line per role with its details and its own edit and remove; editing replaces only that line; "without a character" for a role without one; the accessible names of Feature 22; `data-person` on the item, `data-role` on each role. SCSS: top-align the picture for a group, hairline between role lines, the actions at the line's right end on every width; the single-role row's phone layout stays. Update the component's doc comment. Specs (`cast-list.component.spec.ts`): an actor with three roles shows one picture, one name link, "3 roles" and three role lines in order; each line's edit opens the form for that role only and Save emits that role; each line's remove emits that role; a single-role actor still renders as before (no count, no role lines); a series group shows each role's episode count; a role without a character reads "without a character"; the accessible names. `detail.page.spec.ts`: removing one of an actor's two roles asks with "<actor> as <character>" and calls the service with that role's id. Run the touched specs (`npm run test:quick -- --include <spec>`, and `test:quick:full` if a spec has a full variant). Commit `step 30.2: the cast list shows an actor with several roles once`.
- **30.3 Demo.** If `backend/src/demo/resources/demo/seed.json` has no visible actor with two roles on one visible movie and one visible series, add them (Feature 22 "Demo"; plausible characters, the series roles with different episode counts). `DemoSeedCoverageTest`: a visible live entry has two visible roles of one actor. Run `./mvnw -q test -Pdemo -Dtest='Demo*Test'`. Commit `step 30.3: a demo actor with several roles` (skip the commit if nothing changed, and say so in progress.md).
- **30.4 Docs, full suites, manual check, archive.**
  - Docs as built: plan.md Feature 5 "Entry page → UI" describes the grouping (one sentence, pointing to Feature 22); Feature 22 gets "Status: built" and an "As built (step 30)" list of the closest readings; Build order entry 30 says built; architecture.md: add `groupRolesByActor` where `utils/cast.ts` is described (if it is); future-features.md's "Multi-Character Actor Display" line → `archive/future-features-built.md`.
  - Full suites: `npm test -- --watch=false` in `frontend/` (all spec variants, all builds, the build check); `./mvnw -q test -Pdemo -Dtest='Demo*Test'` if 30.3 changed the seed. All green.
  - Manual check on the demo (CLAUDE.md → Commands: `docker compose --profile demo up -d --build db-demo app-demo`, 127.0.0.1:8081; never the real `app` / `pmdb-db`), in the built-in browser: the movie's and the series' Cast tab show the multi-role actor once with one line per role; edit one role's character, save, and only that line changes; remove one role (confirm) and the actor stays with the other roles (then a single-role row as before); at phone width (375 px) the role lines keep their buttons on the line and nothing scrolls sideways; full mode shows the badge once. Then `docker compose rm -sf app-demo db-demo` and check `docker compose ps` shows the real services unchanged.
  - Archive per CLAUDE.md: this step's description → `archive/build-steps-done.md` (a one-line pointer stays), its checklist → `archive/progress-archive.md` when the next step starts.
  - Commit `step 30.4: docs as built, full suites, demo check`.

**Done when:** on the entry page's Cast tab an actor with several roles shows once (picture, name, "N roles") with one line per role, each with its own edit and remove that act on that role only; a single-role actor looks as before; the group order follows the best billing order; no backend change; the demo shows the layout on a movie and a series; all frontend suites and the build check are green.
