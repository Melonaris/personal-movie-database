# Code review 2026-11-21 (actors, step 14.1)

Read-only review of step 13 (Feature 5, actors / cast): `git diff f494b61 94068e8` (f494b61 = the design commit, 94068e8 = `step 13: self-review cleanup`), backend and frontend, checked against `CLAUDE.md`, `docs/plan.md` (Feature 5 with D1–D4 and "As built: closest readings", Feature 3 leak checklist and residual risks 1, 4, 5, 6, 7, Feature 4, Backup & export), `docs/architecture.md` ("Hidden filtering", "Normal and full build", "Cast (actors)", "Export and import", the add-a-field checklist) and progress.md (Session 31, "Review notes → Step 13"). No application code was changed.

Test status: the suites were not re-run for this review (nothing changed since the last run). Last recorded at `94068e8` (progress.md, Session 31): backend 455 tests, 0 failures, 5 skipped live; frontend 309 specs per build (normal 284 + 25 skipped, full 299 + 10 skipped); both production builds, the architecture check and the build check green. `LoginTest.bothLoginsHaveSimilarTiming` failed once more in a full run (ratio 1.41 > 1.3) and passed alone (R56).

How it was checked besides reading: the production builds in `frontend/dist/` (built 2026-11-21 20:26, after HEAD's commit at 20:23) were searched for actor-hiding traces; a throwaway `java.net.URI` probe (scratchpad, deleted) confirmed which picture URLs the backend refuses (R59). Nothing was committed besides this file.

Every finding has a `Status:` line for the fixers. Update it to `done (<commit>)`, `won't fix (<reason>)` or `moved to R<n>`. Commit messages: `review R<n>: <what>`.

**Layers:** docs, model/schema, repository, service, controller, security, frontend, tests, ops (scripts/Docker).
**Sizes:** S = mechanical, < 30 min; M = local design change; L = cross-cutting.

**Summary:** hidden mode holds. No path was found by which normal mode or a visitor without a session learns about a hidden actor, an actor only hidden or trashed entries use, a hidden entry's roles, or that actors can be hidden, beyond the documented residual risks 1, 4, 5 and 7. The one hidden-mode defect is a write race (R58: a normal-mode picture change can write `person.hidden` back). The rest is a rule gap for the new link-only methods (R54), doc drift (R55), a flaky test (R56), missing tests (R57), a frontend / backend mismatch in the picture rule (R59), two design refinements that need the user (R60, R61), and small cleanups.

---

## Wave 1: rules and docs

Make the rules and docs match the code and add the missing checks first, so the later waves are verified automatically.
**Suggested model:** sonnet, medium effort (all findings are S).

### R54: The rules don't name step 13's link-only repository methods, and nothing restricts who calls them
- **Files:** `CLAUDE.md` 17, 18, 63; `docs/architecture.md` 58; `backend/src/test/java/com/pmdb/ArchitectureTest.java` 200-211 (`GUARDED_REPOSITORIES`, `UNGUARDED_METHODS`), 301-321 (`REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT`, its description string at 304), `theRulesCatchViolations` (407); callers `service/CastService.java` 188, 194, `service/ImportService.java` 336, `service/LabelService.java` 217, 225, 264.
- **What's wrong:**
  1. CLAUDE.md line 18 lists the deliberate non-filtering methods as "`GenreRepository.findForLinking` (link-only) and `remove(ctx, x)`". Step 13 added two more, `PersonRepository.findForLinking` (an actor by TMDB person id, hidden or not) and `CastRoleRepository.roleKeysOf` (every role key of an entry, also a hidden actor's). They are documented in architecture.md ("Cast (actors)" → Hidden filtering), not in the rules every subagent reads first (review note 13.6).
  2. CLAUDE.md 17 names the rows reached through their entry as "watch data, seasons" (roles are now a third kind, through `castVisibleTo`); CLAUDE.md 63 and architecture.md 58 say "every endpoint and query that returns entries, tags, genres or counts", which no longer covers actors and roles.
  3. The link-only methods are the only places where hidden rows enter the service layer unfiltered, and they take a `SessionContext`, so `REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT` lets any class call them. Today only the three linking services do, and only to link. A later "show the actor of this TMDB person" built on `findForLinking` would be a normal-mode leak that no rule catches; only `HiddenModeLeakTest` would catch it, and only if its seed covers the case.
- **Fix:**
  - CLAUDE.md 18: "Non-filtering by design: the link-only `GenreRepository.findForLinking` and `PersonRepository.findForLinking`, `CastRoleRepository.roleKeysOf` (the duplicate skip) and `remove(ctx, x)`; only the linking services call them (ArchUnit-checked)." CLAUDE.md 17: "(watch data, seasons; roles through `castVisibleTo`)". CLAUDE.md 63 and architecture.md 58: "entries, tags, genres, actors, roles or counts". CLAUDE.md is the coordinator's file: the fixer edits it as part of this approved wave and says so in the report.
  - `ArchitectureTest`: a rule `LINK_ONLY_METHODS_ONLY_WHERE_THEY_LINK`: calls to `GenreRepository.findForLinking` only from `com.pmdb.service.LabelService`, to `PersonRepository.findForLinking` only from `CastService` and `ImportService`, to `CastRoleRepository.roleKeysOf` only from `CastService` (a `Map<String method, Set<String> callers>` checked with an `ArchCondition` over `getMethodCallsFromSelf()`, like `REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT`). Add a bad fixture class that calls `PersonRepository.findForLinking` and assert it in `theRulesCatchViolations`. Change the description string at 304 to "call the guarded repositories only through methods taking a SessionContext". List the rule in architecture.md's ArchUnit sentence (line 59) and next to "Deliberately non-filtering, link-only" (line 180).
- **Layer:** docs, tests · **Size:** S · **Depends on:** none
- Status: done (this commit)

### R55: Docs drift from the code built in step 13
- **Files:** `docs/plan.md` 188, 198, 271, 278; `docs/architecture.md` 177, 192, 196, 226.
- **What's wrong:**
  1. **Residual risk 5 (plan.md 198)** says the normal build keeps "three empty stand-ins with neutral names (`app-item-badge`, `app-entry-options`, `app-list-options`)". The normal build now has a fourth, `app-person-options` (one per role in the entry page's cast and on the person page; seen in `dist/frontend/browser`), and a stand-in service, `PersonOptionsService.save`, which returns `of(null)` and is called by the detail and person pages. Both are neutral and carry no marker, but the residual risk must list what a normal session can see.
  2. **"Every endpoint that takes a person id answers their id with the bare 404 of an unknown id"** (plan.md 188, 278; architecture.md 177): D4's `POST /api/entries/{id}/cast {person: {id}}` takes a person id in the body and answers an unseen actor with the 400 `person.id` "is not a known actor", exactly like an unknown id (plan.md D4, tested in `HiddenModeLeakTest.everyOperationOnAnActorNormalModeCannotSeeIsA404`). The behaviour is right; the sentence is not.
  3. **Pictures in the actor suggestions** (plan.md 271: "shown everywhere the app shows that actor (... and the actor suggestions (D2))"): the suggestions of `cast-add` and of the query builder show the name (and in the full build the badge), no picture.
  4. **`utils/cast.ts` "role sorting" / "role order"** (architecture.md 196, 226): there is no sorting in `utils/cast.ts` (the server sorts, `CastSpecs.ROLE_ORDER`); it has the picker rows ↔ picks and `episodesText`.
  5. architecture.md 192 (D2): "whose actor `castVisibleTo`-style is not hidden": the code uses `VisibilitySpecs.linkedPersonVisibleTo` (as architecture.md 87 says).
- **Fix:** edit the five places. 1: "the normal build keeps four empty stand-ins with neutral names (`app-item-badge`, `app-entry-options`, `app-list-options`, `app-person-options`), which render nothing, and the stand-in service `PersonOptionsService`, whose `save` does nothing". 2: "every endpoint that takes a person id answers their id exactly like an unknown id: the bare 404 in a path, D4's 400 `person.id` in a body". 3: drop "and the actor suggestions (D2)" (recommended: no image loads while typing), **or** the user wants small pictures in the suggestions, then it is a frontend change in `cast-add` and `label-chips` instead (user decision, see the list at the end). 4: "`utils/cast.ts` (picker rows ↔ picks, the episode text)". 5: "whose actor is not hidden in normal mode (`linkedPersonVisibleTo`)". No code change.
- **Layer:** docs · **Size:** S · **Depends on:** none (R60 edits the role-key text in plan.md and architecture.md, R61 the import's "As built" line)
- **User decision (2026-11-21) on item 3, verbatim:** "don't remove it from plan.md and don't show pictures automatically. Build "picture on request" in the actor suggestions instead:
  - Every row of the actor suggestion drop-down (the search builder's "actor is …" and the entry page's add-actor input) gets a small icon at the right of the name.
  - Actor with a picture URL: a normal image icon, tooltip "Click to open image". Clicking it does NOT select the actor and does NOT close the list. It shows a small thumbnail of that one actor's picture next to or under the row. Clicking it again, or another row's icon, closes it; Escape closes it; reachable with Tab.
  - Actor without a picture URL: the same icon struck through (e.g. Material's hide_image), tooltip "No image available", not clickable. Keep the icon in every row so the names stay aligned.
  - The image is only added to the page when clicked, with referrerpolicy="no-referrer", and falls back to the stand-in graphic if it doesn't load. Nothing loads while typing.
  - Hidden mode: use only the picture URL already in the session-filtered suggestion data; no new endpoint that skips the hidden check. Normal mode only ever gets actors it may see. That an actor with a full-mode picture shows "has a picture" in normal mode falls under the accepted residual risk 7; note that there.
  - Update plan.md Feature 5 to describe this instead of "pictures in the suggestions", plus architecture.md if needed.
  - Tests: specs for both builds covering both icon states, that a click shows only that one picture without selecting, and the fallback on a broken image. The build check stays green.
  - Put it into the wave that fits (frontend, Wave 4) as part of R55, and size it accordingly."
- **Split:** items 1, 2, 4, 5 (docs) stay in wave 1; item 3 becomes **R55b** in wave 4 (frontend, size M).
- Status: items 1, 2, 4, 5 done (wave 1); item 3 done as R55b (this commit; part a457506): the user's "picture on request" (`components/suggestion-picture`, `utils/suggestion-pictures.ts`, view-only `person-picture`), plan.md Feature 5 and residual risk 7, architecture.md "Cast (actors)". Closest readings: the thumbnail opens next to the icon inside the row; Escape closes the thumbnail first and the list with the next Escape; Tab reaches the icon only from a row highlighted with the arrow keys (otherwise Tab leaves the list as before), and Tab / Shift+Tab / the arrow keys on the icon return to the input; typing or the list closing closes the thumbnail; clicking the struck-through icon does nothing (not even select the row)

### R56: `LoginTest.bothLoginsHaveSimilarTiming` is flaky in a full run
- **Files:** `backend/src/test/java/com/pmdb/controller/LoginTest.java` 199-218; `backend/src/test/java/com/pmdb/service/AuthServiceUnitTest.java` 73 (`everyLoginChecksBothHashes`); `docs/plan.md` 377 (Verification "both logins have similar timing").
- **What's wrong:** the test times 15 rounds of `AuthService.login` per password (both BCrypt checks plus a session insert), takes the fastest of each and requires a ratio below 1.3. Both test hashes have the same cost (`$2a$10$`, `src/test/resources/application.properties`) and `login` always runs both checks, so a real difference is impossible by construction; what the test measures under a full run is machine noise (other threads of the test JVM, Testcontainers, a Windows laptop's CPU scaling). It failed again at 1.41 and passed alone, so it can break a wave's "all tests green" gate for no reason. It is a finding: a gate that fails at random gets ignored, and then it no longer guards anything. The deterministic guarantee already exists (`AuthServiceUnitTest.everyLoginChecksBothHashes` checks that every login calls the encoder for both hashes).
- **Fix:** keep the test (plan.md's Verification asks for it) but make it robust: 30 rounds, alternating which password goes first in each round, the minimum per password, and up to 3 attempts before it fails (each attempt warms up again; fail with the last attempt's numbers). Keep the 1.3 limit. Add one sentence to plan.md 377: "both logins have similar timing (`LoginTest`, retried against noise; the structural guarantee is `AuthServiceUnitTest.everyLoginChecksBothHashes`)". Run the full suite three times to see it stay green.
- **Layer:** tests, docs · **Size:** S · **Depends on:** none
- Status: done (this commit; three full runs at the end of wave 1)

### R57: Tests missing for three as-built behaviours
- **Files:** `backend/src/test/java/com/pmdb/controller/CastTest.java`, `backend/src/test/java/com/pmdb/service/CastServiceTest.java`, `backend/src/test/java/com/pmdb/controller/ExportImportTest.java`; code `service/EntryService.java` 167-181 (update), `service/ImportService.java` 333-346 (`createPeople`).
- **What's wrong:** plan.md "As built: closest readings" states these, but no test pins them:
  1. "`addCast` on an update is resolved against the TMDB id the entry has *after* the update" (`EntryService.update`: `input.mentions("tmdbId") ? input.tmdbId() : entry.getTmdbId()`). A refactoring that resolves against the stored id would pass every test.
  2. "An update with `addCast` changes `updatedAt`; role edits, removals and roles added by hand don't." Untested both ways.
  3. Two file actors with the same `tmdbPersonId` (a hand-merged file) are linked to one actor row only because `findByTmdbPersonId` triggers Hibernate's auto-flush of the first, still pending `Person`. If that ever changes (flush mode, a cached lookup), the second insert hits `person.tmdb_person_id`'s unique constraint and the whole import fails with the generic 400 `request` "conflicts"; no test would say why.
- **Fix:** write the tests (they pass today; behaviour doesn't change):
  - `CastServiceTest.addCastOnAnUpdateResolvesAgainstTheNewTmdbId`: an entry with `tmdbId` 949 (Heat); `update(NORMAL, id, input().set("tmdbId", 935).addCast(new CastPick(MANDRAKE, null, false)))` attaches Mandrake; `set("tmdbId", null)` with a pick → `FieldValidationException` with `addCast` "needs the entry's TMDB id". Use the role-key constants, not literals (R60 changes them).
  - `CastTest.onlyAddCastTouchesTheEntry`: `updatedAt` moves after a PATCH with only `addCast` (also when every pick is skipped as already attached) and stays after `POST`, `PATCH` and `DELETE` on `/api/entries/{id}/cast...`.
  - `ExportImportTest.twoFileActorsWithOneTmdbIdBecomeOneActor`: a version 2 file with actors `a` and `b`, both `tmdbPersonId` 12446, each with a role on one entry → 200, one `person` row with that id, two roles on it.
- **Layer:** tests · **Size:** S · **Depends on:** none
- Status: done (this commit)

---

## Wave 2: correctness and hidden mode

Bugs and leak risks; each starts with a failing test.
**Suggested model:** sonnet, medium effort (both S). Run the full suites with every leak-checklist test after the wave.

### R58: A normal-mode picture change writes `person.hidden` back (no `@DynamicUpdate` on `Person`)
- **Files:** `backend/src/main/java/com/pmdb/model/entity/Person.java` 29-31; `service/PersonService.java` 43-52 (`setPicture`, `removePicture`); compare `model/entity/Entry.java` 30-41.
- **What's wrong:** Hibernate's default `UPDATE` writes every updatable column of a dirty entity. A normal-mode `PUT` or `DELETE /api/people/{id}/picture` loads the actor (`hidden = false`, else it would be a 404), changes `picture_url` and on commit writes `hidden = false` with it. If full mode hides the actor between that load and that commit (two browsers, or a slow request), the normal session's write **un-hides the actor**: from then on normal mode sees it everywhere. The reverse race loses a picture (full mode's `PATCH hidden` writes the old `picture_url`). plan.md promises that `person.hidden` is "set only in full mode", and `Entry` has `@DynamicUpdate` for exactly this reason ("so a normal-mode edit never writes `hidden`"); `Person` is the first other entity with a `hidden` column that normal mode writes. The window is small in a single-user app, but it is the one way found in this review by which normal mode can change what is hidden.
- **Fix:** test first, `EntityMappingTest.aPictureChangeNeverWritesTheHiddenFlag` (or in `CastServiceTest`): in a `TransactionTemplate`, load a visible actor with `PersonRepository.find(SessionContext.NORMAL, id)` (it needs a role on a visible entry), then run `update person set hidden = true where id = ?` in a separate transaction (`TransactionTemplate` with `PROPAGATION_REQUIRES_NEW`, so it commits at once), then `setPictureUrl("https://example.org/a.jpg")`, flush and commit; assert `select hidden from person` is still true. It fails today. Then add `@DynamicUpdate` (`org.hibernate.annotations.DynamicUpdate`) to `Person`, with the same Javadoc sentence as on `Entry`. `CastRole` has no hidden column and needs nothing.
- **Layer:** model/schema · **Size:** S · **Depends on:** none
- Status: done (this commit)

### R59: The frontend accepts picture URLs the backend refuses
- **Files:** `frontend/src/app/utils/picture-url.ts` 10-21 (`checkedPictureUrl`), 23-25 (`isPictureUrl`); `frontend/src/app/utils/picture-url.spec.ts`; `backend/src/main/java/com/pmdb/service/PictureUrls.java` 36-55 (`valid`); `backend/src/test/java/com/pmdb/service/PictureUrlsTest.java`; `docs/plan.md` 270.
- **What's wrong:** plan.md says the frontend checks "the same rule" as the backend. The backend parses the URL with `java.net.URI`, which (confirmed with a probe) refuses `"`, `<`, `>`, `\`, `^`, `` ` ``, `{`, `|`, `}`, `[` / `]` outside the host, and a `%` not followed by two hex digits (`https://e.com/a|b.jpg`, `https://e.com/img[1].jpg`, `https://e.com/a%zz.jpg`). The frontend only checks the scheme, the host, `@` in the authority, whitespace and length. A user who pastes such a URL passes the instant check and then gets the server's "must be an http or https URL of at most 2000 characters", which is wrong about the actual reason. Nothing unsafe gets through (the backend is the stricter side, and Angular binds `[src]` as a property).
- **Fix:** test first: add the three URLs above (plus one with `"` and one with `{`) to both `PictureUrlsTest.everythingElseIsRefused` and `picture-url.spec.ts` "refuses everything else", and a URL with `@` in the path (`https://m.media-amazon.com/images/M/MV5B@._V1_.jpg`, accepted by both) to the accepted cases; keep the two case lists identical, with a comment in each naming the other. The spec fails today. Then make `checkedPictureUrl` also refuse `/["<>\\^`{|}]/`, `[` or `]` after the authority, and `/%(?![0-9a-fA-F]{2})/`. Recommended: the frontend follows the backend (the backend's parser is the rule, and the database CHECK only backstops it). The alternative is to loosen the backend to the frontend's check (user decision, see the end). Add to plan.md 270: "a valid URI (no `"<>\^`{|}`, `[ ]` only in the host, `%` only as an escape)". While in the file: `isPictureUrl` is unused by application code and `MAX_PICTURE_URL` is only used inside the file; remove `isPictureUrl` (and its spec lines) and un-export `MAX_PICTURE_URL`.
- **Layer:** frontend, tests, docs · **Size:** S · **Depends on:** none
- **User decision (2026-11-21):** "Frontend follows backend" (as recommended).
- Status: done (this commit)

---

## Wave 3: foundations, bottom-up (model → repository/specs → services)

**Suggested model:** opus, high effort (R60 is M); R61 alone would be sonnet, medium.

### R60: The role keys of a split character text change when TMDB adds or removes a character
- **Files:** `backend/src/main/java/com/pmdb/service/TmdbMapper.java` 129-145 (`roles`); `backend/src/test/java/com/pmdb/service/TmdbMapperTest.java` 137 (`severalCharactersInOneTextAreOneRoleEachWithNumberedKeys`); the key constants in `controller/CastTest.java` 41-45, `service/CastServiceTest.java` 49-53; `frontend/src/app/testing/test-tmdb.ts` 69; `docs/plan.md` 251, 258; `docs/architecture.md` 184.
- **What's wrong:** an unsplit role's key is TMDB's `credit_id` (`X`), the parts of a split text are `X#1`, `X#2`, ... So the key of the *same* character depends on how many characters TMDB has written into the credit at the time:
  - TMDB edits "Mandrake" to "Mandrake / Muffley": the attached role keeps `X`, TMDB now has `X#1` (Mandrake) and `X#2`. The comparison screen shows Mandrake as not attached, and ticking it adds a second Mandrake role (the duplicate skip compares keys only).
  - TMDB edits "Mandrake / Muffley" to "Mandrake": the attached `X#1` and `X#2` match nothing; TMDB's `X` (Mandrake) is offered again.

  plan.md says changes TMDB makes to an attached role are not offered (closest reading); it doesn't say that such a change can offer an attached role again as a new one, which leads to duplicates the user has to notice and remove. The common TMDB edit is appending or removing the *last* character of a credit.
- **Fix (user decision: it changes plan.md's key rule):** the first part of a split text keeps the bare `credit_id`; the later parts get `<credit_id>#2`, `#3`, ... (1-based positions as today, so `#1` is never used). Then a credit that gains or loses trailing characters keeps the key of its first character; insertions or reorderings in the middle still shift the later keys (say so in plan.md). Test first: `TmdbMapperTest.aCharacterAddedToACreditKeepsTheFirstRolesKey`: `TmdbMapper.roles("X", "Mandrake", null)` and `roles("X", "Mandrake / Muffley", null)` both give `X` for Mandrake, the second also `X#2` for Muffley. Then change `roles`, update `severalCharactersInOneText...` (`X`, `X#2`, `X#3`), `MANDRAKE` in `CastTest` and `CastServiceTest` (bare id), `test-tmdb.ts` (`c1`), and plan.md 251 ("the first part keeps the `credit_id`, the later ones are `<credit_id>#2`, ...") and 258, architecture.md 184. **Precondition:** progress.md says V5 has not run on the user's real database yet, so no stored keys need changing. If roles were attached there already, add `V6__role_keys.sql`: `UPDATE entry_cast SET tmdb_role_key = left(tmdb_role_key, -2) WHERE tmdb_role_key LIKE '%#1'`, with a migration test in the style of `CastMigrationTest`.
- **Layer:** service, tests, docs · **Size:** M · **Depends on:** R57 (its new test uses the constants)
- **User decision (2026-11-21), replaces the fix above, verbatim:** "Drop TMDB role keys (tmdb_role_key and the #1/#2 numbering). V5 hasn't run on my real DB, so change V5 directly.
  - Actors keep tmdb_person_id as the matcher (unchanged).
  - A role counts as attached when the entry already has a role for the same actor with the same character name (ignore case and extra spaces).
  - Comparison screen: attached pairs show ticked; unticking removes that role on save; unattached pairs show unticked, and ticking adds them. The save request gets "remove roles" next to addCast.
  - The server refuses to add a pair that already exists, so no duplicates.
  - A character renamed on the entry page isn't recognised (shows TMDB's name unticked): accepted.
  - Update plan.md Feature 5 and architecture.md to match."
- **Coordinator note:** the user explicitly allowed editing `V5__cast.sql` (it has not run on the real database); `CastMigrationTest` and every Testcontainers database start fresh. Export/import file version 2 loses `tmdbRoleKey`. New size: **M–L** (backend mapping, DTOs, save request, comparison screen, export/import, tests); wave 3, opus, high.
- Status: done with the user's design (this commit; parts f3baee2 backend, 9dcee88 frontend). Closest readings (plan.md Feature 5 "As built (review R60)"): a pick is `{tmdbPersonId, tmdbCharacter, character, voice}` (TMDB's character finds the role and its episode count, the user's character is what the duplicate skip compares); `removeCast` is a field of the existing entry update, skipped silently for any id the session can't use (a hidden actor's role, another entry's, unknown); the duplicate skip compares against every role of the entry via the link-only `CastRoleRepository.rolePairsOf` (replaces `roleKeysOf`; ArchUnit rule, architecture.md and CLAUDE.md updated); no unique index in V5; D4 keeps "no duplicate check"; the import ignores an old file's `tmdbRoleKey` (no version bump) and counts a repeated actor + character once.

### R61: The import creates the actors that only skipped entries use
- **Files:** `backend/src/main/java/com/pmdb/service/ImportService.java` 116-127 (`importFile`), 333-346 (`createPeople`); `docs/plan.md` 318 ("As built": "The import creates every actor of the file").
- **What's wrong:** `createPeople` creates (or links) every actor of the file before the entries, also those whose only roles are on entries the user skipped. Skipping is how the user leaves out duplicates the preview reported, so re-importing an export into a library that still has those entries is the typical case. Then every actor *without* a TMDB id among the skipped entries' roles (all actors added by hand, D4) is created again as a roleless duplicate, on every such import. In normal mode such an actor doesn't exist; in full mode it is listed in the suggestions and has an empty person page (review note 13.7), and nothing ever removes it. "Skip" should leave nothing of the skipped entries behind. The "as built" reason (a full-mode round trip keeps actors without any role) holds for actors that no entry of the file uses, not for actors that only skipped entries use.
- **Fix (user decision: it changes an "as built" reading):** create an actor if a role of a non-skipped entry names it **or** no entry of the file names it at all (the roleless actors of a full export); leave out actors only skipped entries name. Validate every actor as today (positions stay `people[i]`). Test first: `ExportImportTest.anActorOnlySkippedEntriesUseIsNotCreated`: actors `a` (role on entry 0), `b` (role only on entry 1), `c` (no role), imported with `skip: [1]` → `a` and `c` exist, `b` doesn't; the same file without `skip` creates all three. Update plan.md 318.
- **Layer:** service, docs · **Size:** S · **Depends on:** R57 (its import test)
- **User decision (2026-11-21):** "Don't create those" (as recommended).
- Status: done (this commit). `ExportImportTest.anActorOnlySkippedEntriesUseIsNotCreated` failed before the fix (Actor B was created).

---

## Wave 4: upper layers (controllers, DTOs, mappers, then frontend)

**Suggested model:** opus, high effort (since R55b, the user's "picture on request" design for R55 item 3, is M and frontend/hidden-mode relevant). Order: R62, then R55b (see R55 for the user's verbatim design).

### R62: A malformed `hidden` in an import file is reported without its position
- **Files:** `backend/src/main/java/com/pmdb/controller/mapper/ImportMapper.java` 43-53 (people), 95-97 (entries), 115-121 (`labels`); `controller/mapper/HiddenFlag.java` 15-20, 34-36.
- **What's wrong:** for a full session `HiddenFlag.parse` turns a `hidden` that is not a boolean into the 400 `{"hidden": "Hidden must be true or false"}`. In an import that key names neither the actor (`people[57]`), the entry nor the label, so the user can't find it in a large file; every other import error carries its position (R43 did this for mistyped values). Step 13 adds the actors' `hidden` to the two existing cases. Full mode only (normal mode never reads the value), so nothing leaks; an export always writes booleans, so it needs a hand-edited file.
- **Fix:** test first: `ExportImportTest.aMalformedHiddenIsReportedWithItsPosition` (full session): `people[1].hidden: "x"`, `entries[0].hidden: 1`, `entries[0].tags[0].hidden: "yes"` → 400 with exactly the keys `people[1].hidden`, `entries[0].hidden`, `entries[0].tags[0].hidden`; the same file in normal mode → 200. Then map with indices in `ImportMapper` and a helper `hiddenAt(String position, Object raw)` that catches the `FieldValidationException` of `HiddenFlag.parse` and throws one keyed `position + ".hidden"` with the same message (`labels` gets its list's position prefix, e.g. `entries[0].tags`). Collect all of them into one `FieldValidationException` if that is simple; the first is enough otherwise.
- **Layer:** controller · **Size:** S · **Depends on:** none
- Status: done (this commit): all malformed `hidden` values of the file are collected into one 400 (`ImportMapper.hiddenAt`); `toImported` for one entry now takes its index (`FieldPlumbingTest` adjusted)

---

## Wave 5: mechanical cleanup

Only code that waves 2-4 don't change.
**Suggested model:** sonnet, medium effort.

### R63: Leftovers of step 13
- **Files:** `backend/src/main/java/com/pmdb/service/PersonService.java` 72-76; `backend/src/test/java/com/pmdb/service/CastServiceTest.java` 392-404; `backend/src/main/java/com/pmdb/controller/dto/cast/PictureRequest.java`; `backend/src/main/java/com/pmdb/controller/mapper/CastMapper.java` 1-21; `backend/src/main/java/com/pmdb/controller/dto/export/ExportResponse.java` 17.
- **What:**
  1. `PersonService.get` is only called by `CastServiceTest`. Remove it; the test reads the actor with `PersonRepository.find(ctx, id)` or a `jdbc` query.
  2. `PictureRequest.MESSAGE` repeats `PictureUrls.MESSAGE`, and `@Size(max = 2000)` repeats `PictureUrls.MAX_LENGTH` (review note 13.5). Both are compile-time constants, and a controller DTO may depend on `service/` (controller → service is the allowed direction; `ArchitectureTest` has no rule against it), so use `message = PictureUrls.MESSAGE`, `max = PictureUrls.MAX_LENGTH` and drop the copy. `CastTest.picturesAreSetChangedAndRemovedByUrl` keeps comparing the two answers byte for byte.
  3. `CastMapper`'s imports are out of order (`EntryView`, `EntryWithStates`, `PersonEntries` and `java.util.function.Function` between the DTO imports, `NewRoleRequest` after `PersonView`).
  4. `ExportResponse.READABLE_VERSIONS` uses a fully qualified `java.util.Set`; import it.
- **Layer:** service, controller, tests · **Size:** S · **Depends on:** none
- Status: done (this commit): all four items applied; ArchitectureTest has no rule against the DTO to `service/` constant use.

---

## Wave 6: large cross-cutting changes (each needs the user's explicit go)

None proposed. The two large alternatives step 13's design considered stay rejected by the user's decisions of 2026-11-21 and are not re-raised:
- **A picture per mode** (`picture_full_access`, like `saved_search.full_access`), which would close residual risk 7: cost about a day (schema, every person DTO, import / export, the picture endpoints and the UI by mode) and every actor's picture stored twice; benefit: normal mode never sees a picture set in full mode. The user accepted residual risk 7 instead.
- **A second actor row per mode** (like tags' `(lower(name), hidden)`), which would close residual risk 4: cost a merge on every hide and unhide, and duplicates of one TMDB person; benefit: none beyond risk 1, which stays anyway. Approved as designed (link the one row, hidden or not).

---

## Checked, not findings

- **The full-only `PATCH /api/people/{id}`** lives in `FullAccessPersonController` (`@FullAccessOnly`), no normal endpoint uses the path `/api/people/{id}` itself (`PersonController` maps only `/api/people`, `/{id}/entries`, `/{id}/picture`), and `HiddenModeLeakTest.everyFullOnlyEndpointAnswersOtherSessionsLikeAnUnknownPath` compares 7 methods × 4 bodies × 6 ids (incl. the hidden and the only-hidden actor) with an unknown path, for a normal session and without one (`EntryApi.whole`: status, every header, body). `PersonService.setHidden` refuses a normal session a second time.
- **`check-architecture.mjs`'s new allowance** (`HttpClient` in `services/*.service.full.ts`) can't be abused to put full-mode HTTP into the normal build: it only applies in `services/`, a `.full.ts` is compiled only into the full build, every `.full.ts` needs its stand-in and its `fileReplacements` entry, no shared file may name it, and shared callers are type-checked against the stand-in's API in the normal build. A stand-in that itself called the full-only endpoint would be a `.service.ts` (allowed before step 13 too); its body `{hidden}` would trip the build check's `hidden` marker.
- **The normal build** (`dist/frontend/browser`, built after HEAD) has no `hide-actor`, no `PATCH` of `/api/people/{id}` and no "Hidden" text; it has `app-person-options` (the empty stand-in) and `PersonService`'s `/api/people/...` URLs. The full build has the toggle, its class and the call. No new build-check marker is needed: `.hide-actor` is only in a `.full.scss` (like `.hide-toggle`, review 11.3c), and R51's source rule keeps shared code from naming the full file. Residual risk 5's text is outdated (R55).
- **Responses and errors**: person DTOs come in two shapes (`PersonResponse` without `hidden`); the role DTO has no mode-dependent property; `addCast[i]...`, `people[i]...` and `entries[i].cast[j]...` keys are computed from the request only; Bean Validation runs before the 404 lookups, so a bad body answers the same for any id; D4's `person.id` for an unseen actor equals an unknown id (tested); the import's validation never reads the database.
- **Counts and order**: the entry's cast, the person page (only visible live entries, never a count of others), the suggestions (`personVisibleTo` before `limit`) and the export only contain visible rows; the TMDB cast drops hidden actors before the first 20 are taken (tested: still 20, Al Pacino missing, De Niro first); `attachedRoleKeys` only has visible roles' keys.
- **The search's `actor` condition**: EQ / NEQ / IN / HAS_VALUE / IS_MISSING treat an unseen actor exactly like a name no actor has, also an actor only hidden or trashed entries use (the entry is already visible, and `linkedPersonVisibleTo` drops a hidden actor); tested byte for byte against a nonexistent name.
- **Export / import**: normal mode exports exactly the actors of its visible roles (`personVisibleTo` equals "used by an exported role"); full mode exports every actor; the import reads `hidden` raw and only for a full session; linking by TMDB person id is residual risks 4 and 7 as approved and documented by tests.
- **D3**: the TMDB cast DTOs have no profile path (`TmdbCastMemberDto`), so a preview loads no photos; a cast member TMDB flags `adult` never gets one stored; the preview image is in the DOM only while the input is open, with `referrerpolicy="no-referrer"`.
- **Picture rendering**: `[src]` is a property binding (Angular's URL sanitizer turns `javascript:` into `unsafe:`), the backend refuses quotes and angle brackets, there is no style or `url()` binding, a broken image falls back to the stand-in, and the length is bounded in the input, the DTO, the service and the CHECK.
- **TMDB mapping**: the `" / "` split (also empty parts), every `(voice)` token per part, two credits of one person grouped with the lowest order, items without id, name or `credit_id` dropped, keys with room for `#n` under the 100-character CHECK, episode counts only for series (`attach` drops them for movies), duplicate keys within a request and against existing roles (also a hidden actor's) skipped silently.
- **V5 CHECKs vs the service**: name 1-300 (stripped first), character ≤ 200 (trimmed; Bean Validation counts untrimmed, so a 200-character text with padding gets the same message: harmless), order and episode count ≥ 0, role key ≤ 100, picture ≤ 2000 and http(s) (Java is stricter), profile path (one rule, `PictureUrls.isTmdbProfilePath`).
- **Trash and final delete**: roles stay in the trash and come back with a restore; a permanent delete cascades to the roles and keeps the actors (tested).
- **`CastRoleRepository.findAllVisible` doesn't check liveness**: like the seasons', watch events' and watchthroughs' `findAllVisible`, the export keeps only the rows of the live entries it exports; same pattern, not a finding.
- **`cast-add` and the role edit clear the form before the server answers**: the inputs have the server's length limits and the error is shown under the section, so only a network failure loses typed text; not worth a change.

---

## Review notes from progress.md → findings

| Note (Step 13, self-review 13.16) | Finding |
|---|---|
| 1: role queries join `person` three times (`castVisibleTo`, `withPerson()`, the `person.name` sort) | dismissed: correct (many-to-one inner joins, no duplicate rows) and indexed; one join would need a hand-written query or an entity graph shared by spec and sort, for no measured cost at a personal library's size. Revisit if a cast list is measured slow. |
| 2: `CastService.resolve` reads the whole cached title and searches its roles linearly | dismissed: the details request is cached per mode, and at most 200 picks × a few hundred roles is microseconds. |
| 3: the import creates every actor, also those only skipped entries use | R61 |
| 4: the comparison screen never offers TMDB's changes to attached roles | R60 for the part that is a defect (a changed split text offers an attached character again under a new key); the rest is as designed (plan.md Feature 5: such a role is edited on the entry page). |
| 5: `PictureRequest.MESSAGE` repeats `PictureUrls.MESSAGE` | R63 (item 2: a controller DTO may use the service's constant) |
| 6: CLAUDE.md doesn't name `PersonRepository.findForLinking` and `CastRoleRepository.roleKeysOf` | R54 |
| 7: full mode's person page and suggestions list actors without roles | dismissed: full mode sees every actor by design (plan.md Feature 5, export of roleless actors); a roleless actor's page says "No entries with this actor." R61 removes the main source of new roleless actors; a clean-up of unused actors would be a feature decision (future-features.md). |

---

## What's good and should stay

- **One filtering mechanism, extended without a second one.** `personVisibleTo` and `castVisibleTo` are built on `ownerVisibleTo`; both repositories are in `GUARDED_REPOSITORIES`; the two link-only methods null-check the context, are documented as never returned, and are used only to link (R54 makes that a rule).
- **The leak test grew with the feature.** The seed has all three kinds of actors normal mode can't see (hidden, only on a hidden entry, only on a trashed entry) with the secret marker in names, characters and a picture URL; the GET discovery calls every endpoint with their ids; every new write endpoint is in `WRITE_ENDPOINT_TESTS`; person endpoints and D4 are compared byte for byte with unknown ids; residual risks 4 and 7 have tests that document exactly what normal mode learns.
- **The server decides what TMDB says.** `addCast` sends only the key, the character and the voice flag; actor, name, order and episode count are resolved against the cached details request in the session's mode (so the adult rule and the per-mode caches apply), before anything is written, all or nothing.
- **One TMDB request per title.** `append_to_response` puts the cast into the existing details request, `TmdbTitles` is the one place that reads a title, and the WireMock stubs require the parameter, so a client that stopped asking would fail the tests. Real recordings, with the missing TMDB form (two credits of one person) derived and said so.
- **Pictures are defended in depth**: service rule, Bean Validation and CHECK; never fetched by the backend; `no-referrer`, lazy, the D3 preview only in the DOM while the input is open, and nothing applied without the user's choice.
- **The full-build slot pattern was followed exactly** (stand-in with the same API, `fileReplacements`, neutral names, "Hidden" text in the full file only), and the step showed once that a direct import of the `.full` file fails both checks.
- **Export version 2 stays backward compatible** (version 1 files import), with normal and full shapes chosen in the mapper like everywhere else.
- **progress.md and plan.md "As built"** record every closest reading with its reason, which made this review's scope and the user's earlier decisions explicit.

---

## Open user decisions

1. **R60:** first part of a split character text keeps the bare `credit_id` (later parts `#2`, `#3`, ...), so TMDB appending or removing a trailing character no longer offers an attached role again. Recommended (no stored keys need changing while V5 hasn't run on the real database).
2. **R61:** the import leaves out actors that only skipped entries use (roleless actors of the file are still created). Recommended.
3. **R59:** the frontend's picture check follows the backend's stricter URI rule (recommended), or the backend is loosened to the frontend's check.
4. **R55 item 3:** drop "pictures in the actor suggestions" from plan.md (recommended: no image loads while typing), or add small pictures to the suggestions.
5. **Waves:** which waves and findings to apply (step 14.2). Wave 6 is empty.
