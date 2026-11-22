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

`fable` steps may use `opus` instead if usage limits are tight; the choice is noted in progress.md.

From step 4 on, all code follows [architecture.md](architecture.md): package by layer in the backend (`controller/` with `dto/` and `mapper/`, `service/`, `repository/` with `spec/`, `model/`), by type in the frontend (`models/`, `services/`, `pages/<name>/`, `components/<name>/`, `utils/`, `testing/`). Every new query that returns entries, tags, genres or counts is a repository method taking `SessionContext` (built from `VisibilitySpecs`), and every new GET or POST endpoint gets a normal-mode test with hidden data seeded.

---

The descriptions of the finished steps 1 to 10, 3R, 12, 13, 14 and 15 are in [archive/build-steps-done.md](archive/build-steps-done.md). Steps R and 11 stay here because later review steps follow their procedure.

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

## Step 16: Trailer
**Model:** opus, high (one session, no subagents: the user's choice) · **Design:** plan.md → Feature 7 · **Runs after:** step 15

- 16.1 Design in plan.md (Feature 7, data model, TMDB, export), this step, the progress checklist; **stop for the user's OK**.
- 16.2 Backend field: V7 (`trailer_key` + `CHECK`, `field_definition` row `('trailer', 'ALL', false, 7)`), `FieldType.TRAILER`, `Entry.trailer`, the field checklist (accessor, `EntryInput` and its two positional calls, `EntryRequest` with `@Size(max = 2000)`, both responses), `service/TrailerLinks` (link or key → key, else 400 `trailer`). Tests: `TrailerLinksTest` (the shared accepted and rejected cases), create / PATCH / clear through the API with the link forms and a rejected link (`TrailerTest`), the `CHECK` rejects a bad key, `EntryRequestValidationTest`, `FieldPlumbingTest`, the startup checks, `/api/fields` shape.
- 16.3 TMDB: `append_to_response=…,videos` and `include_video_language=en,null` in `TmdbClient`, the recorder and every stub mapping; re-record the details (`TmdbFixtureRecorder`, live) and note in plan.md what TMDB sends; edge fixtures (zero, one, several videos, only teasers, only Vimeo, unofficial newer trailer, no language); `model/tmdb/TmdbVideos`, the pick in `TmdbMapper`, `TmdbValues.trailer` (+ `only`), `TmdbService.FIELDS`, `TmdbValuesResponse` / `FullTmdbPreviewResponse`. Tests: `TmdbMapperTest` per pick rule and edge fixture, the preview and the diff carry `trailer`, TMDB without a trailer is no difference, the full-mode preview DTO matches (`FieldPlumbingTest`), the live test asserts `videos` is present.
- 16.4 Security headers in `SecurityConfig` (CSP `frame-src https://www.youtube-nocookie.com; frame-ancestors 'none'; object-src 'none'; base-uri 'self'`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`). Test: `SecurityHeadersTest` on the frontend's `index.html`, an `/api` answer and a 401.
- 16.5 Export / import: `trailer` in `ExportEntry`, `FullExportEntry`, `ImportEntry`, `ImportMapper.toImported` (`present`), file version 4 (import reads 1 to 4), the import checks the trailer (400 `entries[n].trailer`). Tests: the round trip keeps it (`ExportImportTest.seed()`), a link in the file is stored as its key, a bad one is rejected, a version 3 file still imports.
- 16.6 Frontend basics: `utils/trailer-link.ts` (`trailerKey(raw)`, `watchUrl(key)`, `embedUrl(key)`) with the shared cases, models (`Entry.trailer`, `EntryRequest.trailer`, `TmdbValues.trailer`, `FieldWidget` `trailer`), `utils/tmdb-values.ts`, test fields and entries; `components/trailer-dialog` (Material dialog, iframe, close) and `services/trailer.service.ts`. Specs: the util's cases, the dialog renders the nocookie embed URL for a key and removes the iframe on close.
- 16.7 Frontend screens: the `trailer` widget in the entry form (link input, validation error, Preview button disabled while empty or invalid, sends the key, clear), the preview row and the comparison row with their Preview buttons, the detail page's Trailer button (only with a trailer; not in the field rows). Specs for each.
- 16.8 Docs as built (architecture.md: a "Trailer (step 16)" section, the checklist's step 7 note on a field TMDB picks from a list, the security headers), full `./mvnw test` and `npm test -- --watch=false`, a manual check on a throwaway run (`spring-boot:test-run` with the live TMDB, built app on its port, built-in browser): the preview's trailer plays in the overlay, the form previews a typed link before saving, the detail page plays it, closing stops it, the response headers are as designed.
- 16.9 Self-review (read-only, security headers and input validation first) against CLAUDE.md and architecture.md; findings in chat, the user picks, apply, both suites green.
- 16.10 Archive per CLAUDE.md: step 16 and its checklist, future-features.md feature 3 (future-features.md then only has its header).

**Done when:** the trailer comes from TMDB or is set by hand, a typed link can be previewed in the form before saving, the detail page plays it in an overlay without leaving the app, only the YouTube embed origin may be framed, export / import keep it, and all tests and the build check are green.
