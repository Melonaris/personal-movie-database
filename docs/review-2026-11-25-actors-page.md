# Code review 2026-11-25 (Actors page, step 22.6)

Read-only review of step 22 (plan.md → Feature 13): `git diff 42c2414..7a18b10` (42c2414 = the last design commit, 7a18b10 = `step 22.5`; 80 files: `GET /api/people/browse` with `PersonController.browse`, `CastMapper.toBrowseQuery` / `toBrowsePage`, `PersonService.browse`, the fragment `PersonAggregates` / `PersonAggregatesImpl`, `CastSpecs.hiddenOrOnHiddenEntry`, the DTOs, `PersonBrowseTest` and the `HiddenModeLeakTest` additions; the `/people` page, `utils/people-query.ts`, `utils/highlight.ts`, `components/person-item`, `picture-editor`, `picture-dialog`, the `clipped-text` highlight, the changed `person-picture`, the full-build slots `person-mark`, `people-list-options`, `person-menu-options`, `angular.json`, the build check's allowlist entry, the top bar, the docs), checked against `CLAUDE.md`, `docs/plan.md` (Feature 13 with "As built (step 22)"; Feature 5 "Pictures by URL", "Hiding an actor", D1–D4), step 22 in `docs/build-steps.md`, `docs/architecture.md` (Layer rules, Hidden filtering, Cast (actors), "Actors page (step 22)", Frontend, Normal and full build, Demo build) and progress.md (Session 78). Nothing was changed by the review.

Test status at 7a18b10: Session 78 reports `./mvnw test` (656 tests, 6 skipped), `./mvnw test -Pdemo` (697, 10 skipped) and `npm test -- --watch=false` (896 / 919 / 908 passed in the normal / full / demo variants, both build checks) green. The review ran `./mvnw -q test -Dtest='PersonBrowseTest,HiddenModeLeakTest,ArchitectureTest'` (green: 11, 38 and 19 tests, 1 skipped), `npm run test:quick` and `npm run test:quick:full` with the 13 affected specs (people page, person-item, picture-editor, picture-dialog, person-mark, people-list-options, person-menu-options, people-query, highlight, clipped-text, person-picture, person page, app; green: 101 passed / 10 skipped and 106 passed / 5 skipped), `node scripts/check-architecture.mjs` (passed, 229 files) and `node scripts/check-build.mjs` / `--demo` on the builds in `dist/` (made at 11:32, after the 22.5 commit; passed: 50 normal and 51 full files, 29 only in the full build; the demo pair 48 / 49, 30).

How it was checked besides reading: every normal-mode path of the endpoint was followed from the controller to the SQL predicates (`ownerVisibleTo`, `linkedPersonVisibleTo`, `deletedAt`, the count query, `liveEntriesOf`, the mapper's DTO choice, the `hidden` parameter's parsing per mode, the error answers); the normal bundle was searched for the new allowlist pattern (two matches, both in the snack bar chunk); Angular's `linkedSignal` was run in Node to confirm R115; Material 22.2's `MatMenuTrigger._destroyMenu` was read for the menu's close / reopen order (`menuClosed` emits synchronously, so the reopen path in `openMenu` is sound).

Every finding has a `Status:` line for the fixers. Update it to `done (<commit>)`, `won't fix (<reason>)` or `moved to R<n>`. Commit messages: `review R<n>: <what>`. Numbering continues after R113 (the studio review).

**Severity:** bug · test · rule · cleanup · doc · decision. **Sizes:** S = mechanical, < 30 min; M = local design change; L = cross-cutting.

**Summary:** hidden mode holds. In normal mode the page query joins each actor to its roles with `deletedAt is null`, `ownerVisibleTo` (entry not hidden) and `linkedPersonVisibleTo` (actor not hidden), so the listed actors are exactly those `personVisibleTo` admits, and `entryCount` (`count(distinct entry.id)`), `latest` (`liveEntriesOf`, same predicates) and `total` (`count(distinct person.id)` over the same conditions) come from visible live entries only; the trash never counts in either mode. `q`, `noPicture`, `sort` and paging act only on those rows; `hidden` is dropped by the mapper for a normal session whatever its value (and again by `withoutHiddenFilter()` in the service); the normal answer is `PersonListItemResponse` with `PersonResponse`, so no `hasHiddenEntries` or `hidden` property exists; the only 400s (`sort`, a non-boolean `noPicture`, a non-integer `page` / `size`) don't depend on data. `HiddenModeLeakTest` discovers the GET with six `SAMPLE_QUERY` variants and `theActorsPageListsAndCountsOnlyWhatNormalModeCanSee` covers the seed's hidden actor (with a role on a visible entry), the only-on-hidden and only-in-trash actors, counts and `latest` from visible entries, and `hidden=…` changing nothing; no new non-GET endpoint. The normal build has no full-mode code or text (the three slots' stand-ins render nothing and send nothing, `fileReplacements` are in `full` and `full-demo`, the shared models carry no `hidden`), and the new allowlist entry is as narrow as the existing ones (the property name `_animationState` plus the literal; two matches, both Material's snack bar). Also checked and fine: both sorts with their ties, several roles counting once, `latest` in the person page's order (shared comparator), `hasHiddenEntries` for hidden-only, mixed and visible-only actors and its live-entries-only rule, `hidden=true` / `false`, the size clamp and the overflow guard, the URL state and its defaults, the page-past-the-last redirect, the menu's items and its keyboard (Escape, focus return), the dialog's errors, Undo for set and remove, the top bar, the layer and frontend-type rules (ArchUnit and `check-architecture.mjs` green). The findings: one behaviour change in the extracted picture editor (R115), a long-press race (R116), two test gaps (R114, R117), a slide-out shorter than specified (R118), two duplications or nits (R119, R120), and two accessibility decisions (R121 the card's name in the full build, R122 the snack bar's Undo). Wave 1 (rules and docs) has no finding: architecture.md and plan.md "As built (step 22)" describe the code as it is.

---

**The user picked (2026-11-25):** waves 2, 3, 4 and 5 in full, R121 (b) and R122 with a 15 s snack bar (see each).

## Wave 1: rules and docs

Nothing found. The docs of 22.5 match the code (the endpoint, the fragment, the slots, the allowlist entry, the closest readings); the one doc consequence of a finding below is named in its Fix.

---

## Wave 2: correctness and hidden mode

**Suggested model:** opus, high effort (a hidden-mode test, a shared component's state, pointer events).

### R114: The leak test has one visible actor, so it can't see an order or a page boundary that hidden entries would move
- **Where:** `backend/src/test/java/com/pmdb/HiddenModeLeakTest.java` 1268–1318 (`theActorsPageListsAndCountsOnlyWhatNormalModeCanSee`: only Val Kilmer is visible; every normal answer has `total` 1); `PersonBrowseTest.fullModeCountsHiddenEntriesListsHiddenActorsAndMarksHiddenEntries` checks `sort=entries` in full mode only.
- **What's wrong:** Feature 13 → "Hidden mode" says normal mode never counts a hidden entry. The test checks the number on the one item, but not the two places where a count acts without being shown: the order of `sort=entries` and which actors land on which page. With a single visible actor, an order computed from the unfiltered count would pass.
- **Why it matters:** the code is right by construction today (the `ORDER BY` uses the same filtered `count(distinct entry.id)`), but a later change to the order (e.g. a subquery count or a cached count column) would leak the existence of hidden entries through the position alone, and no test would fail.
- **Fix:** in the same test (or a new one beside it) seed a second visible actor with 2 visible entries while Val Kilmer keeps 1 visible and 2 hidden ones; assert `?sort=entries` lists the second actor first in normal mode (and Val Kilmer first in full mode), and `?sort=entries&size=1` puts the second actor on page 0 and Val Kilmer on page 1 with `total` 2.
- **Severity:** test · **Size:** S · **Decision:** no
- Status: done (ee542d5)

### R115: The extracted picture editor drops the typed URL when its actor's data reloads (a change on the person and entry pages)
- **Where:** `frontend/src/app/components/picture-editor/picture-editor.component.ts` 37 (`draft = linkedSignal(() => this.person().pictureUrl ?? '')`); used inline by `components/person-picture`, whose `person` input is replaced on every reload: `pages/person/person.page.ts` 72–77 (`saveOptions` → `load()`, the full build's Hidden toggle), `pages/detail` (every cast change loads the cast again; `cast-list` tracks roles by id, so an open editor of another actor survives with a new `person` object).
- **What's wrong:** before step 22 the draft was a plain signal set once in `open()`; now it is a `linkedSignal` of the person object, which recomputes whenever the input gets a new object, even with the same URL (checked in Node with `@angular/core` 22.2.6: `set('https://typed')`, then a new person object with the same `pictureUrl` → the draft is the stored URL again). So with the picture input open and a URL typed, toggling Hidden on the person page (full build), or saving another actor's picture or role on the entry page, silently replaces the typed text. build-steps 22.4: "the person page behaves exactly as before".
- **Why it matters:** a small data loss in a form; the person-picture specs didn't change, so they don't catch it.
- **Fix:** link the draft to the actor's identity, not the object: `linkedSignal({ source: () => this.person().id, computation: () => this.person().pictureUrl ?? '' })` (the editor is created anew for each opening, so a fresh start per actor is all that's needed). A spec in `picture-editor.component.spec.ts`: type a URL, set a new person object with the same id → the input keeps the typed text; a person with another id → it starts from that one's URL.
- **Severity:** bug · **Size:** S · **Decision:** no
- Status: done (3751d98)

### R116: A long-press can ask for the menu twice, and its click guard can swallow a later tap
- **Where:** `frontend/src/app/components/person-item/person-item.component.ts` 132–140 (`onContextMenu`: ignores a request within `REPEAT_MS` of the last, but doesn't cancel the running press timer), 150–161 (`onPointerDown`: the 500 ms timer requests without looking at `lastRequest`, and sets `swallowClick`), 105–112 (`swallowClick` is cleared only by a click on this item).
- **What's wrong:** two orderings of the same gesture: (a) the browser's long-press `contextmenu` arrives before 500 ms (Android's system long-press timeout is commonly 400 ms): `onContextMenu` requests, the timer still fires 100 ms later and requests again, so `PeoplePage.openMenu` closes the open menu, moves the focus to the row (`menuClosed` without an action) and opens it again: a visible flicker and a focus jump on every long-press. (b) The long-press ends without a click on the item (the menu's backdrop is over the page by then, or the platform sends no click after a long-press): `swallowClick` stays `true`, and the next tap on that row or its ⋮ button does nothing. The spec (`person-item.component.spec.ts` 143) dispatches the click right after the timer, so it covers only the ordering where both happen.
- **Why it matters:** the long-press is the touch way into the menu (plan.md Feature 13 "Context menu"); 375 px phones are the main touch case.
- **Fix:** in `onContextMenu` call `cancelPress()` before anything else (the gesture is handled); in the timer check `Date.now() - this.lastRequest < REPEAT_MS` like `onContextMenu`; clear `swallowClick` at the start of `onPointerDown` (a new gesture) or after `REPEAT_MS`. Specs: `contextmenu` at 400 ms, then the timer → one request; a long-press without a click, then a tap → it navigates. Check on a phone (or Chrome's touch emulation) in 22.7.
- **Severity:** bug · **Size:** S · **Decision:** no
- Status: done (32b86b3)

---

## Wave 3: foundations bottom-up

**Suggested model:** sonnet, medium effort (specs only).

### R117: No spec for the tooltip only when the name is cut, nor for the mark beside a cut name
- **Where:** `frontend/src/app/components/person-item/person-item.component.spec.ts` (no case reads `matTooltip`, `cut` or the tooltip's disabled state); `components/person-mark/person-mark.component.spec.ts` (marks and texts, no cut name); `person-item.component.html` 20–21 / 46–47 (`[matTooltip]="p.name"`, `[matTooltipDisabled]="!cut()"`), `person-mark.component.full.scss` 2–4 (`flex: none`).
- **What's wrong:** build-steps 22.3 asks for specs of "the name cut with "…" and the full-name tooltip only when cut", 22.4 for "the mark kept visible beside a cut name". Neither exists; the behaviour rests on `clipped-text`'s own specs and on CSS.
- **Why it matters:** the tooltip is the only way to read a long name in a row or card; a later change of the item's layout (e.g. dropping `min-width: 0` or the mark's `flex: none`) would break it unnoticed.
- **Fix:** in `person-item.component.spec.ts`: emit `cut` true / false from the `app-clipped-text` (or give the name a narrow width) and assert the link's `MatTooltip.disabled` follows, for a row and a card. In the full variant (`it.runIf(FULL_BUILD)`): a hidden actor with a long name in a narrow row keeps the mark's box inside the row (`getBoundingClientRect` of the svg within the `.name` box) and its `aria-label`.
- **Severity:** test · **Size:** S · **Decision:** no
- Status: done (d08bd40)

---

## Wave 4: upper layers

**Suggested model:** sonnet, medium effort.

### R118: The row slides out in 180 ms, then the list waits 120 ms with a gap
- **Where:** `frontend/src/app/pages/people/people.page.scss` 107–110 (`.leaving-row { animation: row-leave var(--pmdb-motion-base) … forwards }`, `--pmdb-motion-base` is 180 ms in `styles/_motion.scss` 10); `pages/people/people.page.ts` 71 (`LEAVE_MS = 300`), 459 (the reload after `LEAVE_MS`).
- **What's wrong:** plan.md Feature 13: "a row that now has a picture slides out first (about 300 ms)". The slide takes 180 ms; the row then stays as an empty space (opacity 0, its height kept) for the remaining 120 ms until the reload replaces the list. architecture.md says "the `--pmdb-move-row-leave` slide, `LEAVE_MS` 300".
- **Why it matters:** a small visual stutter in the one animation the user approved with the prototype; the timer and the CSS can drift further apart since nothing ties them.
- **Fix:** animate over `--pmdb-motion-slow` (300 ms, already a token; 0 ms under reduced motion like the others), so CSS and `LEAVE_MS` agree; mention the token beside `LEAVE_MS` in its comment.
- **Severity:** cleanup · **Size:** S · **Decision:** no
- Status: done (b6a05d7)

---

## Wave 5: mechanical cleanup

**Suggested model:** sonnet, low effort.

### R119: The view storage functions are copied from the library page
- **Where:** `frontend/src/app/pages/people/people.page.ts` 76–93 (`storedView`, `storeView` with `ACTORS_VIEW_STORAGE_KEY`); `pages/list/list.page.ts` 71–88 (the same two functions with `VIEW_STORAGE_KEY`); also `peopleViewParam` (`utils/people-query.ts` 69–72) beside the library's view parsing.
- **What's wrong:** two verbatim copies differing only in the key, each with its own try/catch; the repo keeps such helpers in `utils/` (the library's state helpers are in `utils/library-query.ts`).
- **Why it matters:** the next fix to the storage rule (e.g. another value, a quota error) has to be made twice.
- **Fix:** `utils/view-storage.ts` with `readView(key): LibraryView | null` and `writeView(key, view)` (both try/catch), used by both pages; the keys stay page constants. No behaviour change; the pages' storage specs stay as they are.
- **Severity:** cleanup · **Size:** S · **Decision:** no
- Status: done (c45d01f)

### R120: Two comment lines were extended past the line width
- **Where:** `backend/src/main/java/com/pmdb/service/PersonService.java` 29 (the class Javadoc's first line, 144 characters), `frontend/src/app/app.ts` 19 (the top bar comment, 132 characters).
- **What's wrong:** text was inserted into a wrapped paragraph without rewrapping; the rest of both files stays within 120.
- **Fix:** rewrap both paragraphs. Comment only.
- **Severity:** cleanup · **Size:** S · **Decision:** no
- Status: done (576dfc3)

---

## Wave 6: large or needing a decision

**Suggested model:** sonnet, medium effort (after the user's choice).

### R121: In the full build a card's accessible name leaves out the mark
- **Where:** `frontend/src/app/components/person-item/person-item.component.html` 19 (`[attr.aria-label]="cardLabel()"`), `person-item.component.ts` 94 (`"<name>, 12 entries"`); rows use `aria-labelledby` on the name span (67–70), which includes `app-person-mark`'s `role="img"` / `aria-label`. plan.md Feature 13 "As built (step 22)": "Cards keep the accessible name "<name>, 12 entries" as specified, so the full build's mark is not read on a card".
- **What's wrong:** the builder followed the plan's wording, but the result is that a screen-reader user in the full build hears "Hidden" on a row and nothing on the same actor's card; the card's `aria-label` overrides everything inside the link. Shared code can't add the word itself (it must not name hiding), but it doesn't need to.
- **Why it matters:** the marks are the full build's main information on this page (and what Only hidden filters by); the list / card switch shouldn't change what is announced.
- **Options:** (a) keep it as built (the plan's literal name; marks are visual on cards). (b) Give the card's link `aria-labelledby="<name id> <count id>"` like the row, so it reads "Val Kilmer Hidden 12 entries" in the full build and "Val Kilmer 12 entries" in the normal one, with no full-mode name in shared code; update plan.md's "As built" line and the card spec (`person-item.component.spec.ts` 91) and add a full-variant case. Recommendation: (b).
- **Severity:** decision · **Size:** S · **Decision:** yes
- **The user's choice (2026-11-25):** (b), cards read the mark like the rows (`aria-labelledby`).
- Status: done (c110d08; plan.md and architecture.md are in the R122 commit)

### R122: The snack bar's Undo is out of reach for keyboard and screen-reader users in 8 seconds
- **Where:** `frontend/src/app/pages/people/people.page.ts` 74 (`MESSAGE_MS = 8000`), 451–454 (`snackBar.open(message, 'Undo', { duration: MESSAGE_MS, politeness: 'polite' })`); the focus goes to the ⋮ button, the row or the search (443–463).
- **What's wrong:** Material's snack bar sits in the overlay container at the end of the page and doesn't take the focus. From the row or the search a keyboard user has to tab past every following row (two stops each, up to 100 rows) and the paginator to reach Undo before it disappears; a screen reader announces the message but there is no quick way to the button. Undo is the plan's only way back after Remove picture, which acts without asking (Feature 13 "After a change"). WCAG 2.2.1 (Timing Adjustable) applies to such a timed control.
- **Why it matters:** Remove picture is one keystroke in the menu; without a reachable Undo, a slip needs the dialog and the old URL (which the user may not have).
- **Options:** (a) keep it (Undo is a convenience for pointer users; the dialog can set the picture again). (b) No auto-dismiss: `duration` 0, the message stays until the next change, a navigation (dismiss it on the page's destroy) or its own close; the plan's "short message" then reads "until the next change". (c) Keep 8 s for pointer users but move the focus to the Undo button when the change came from the keyboard (the menu key, Shift+F10 or Enter on a menu item), and back to the row after Undo or Escape. Recommendation: (b) as the smallest change; record the choice in plan.md Feature 13 "After a change".
- **Severity:** decision · **Size:** S (a, b) / M (c) · **Decision:** yes
- **The user's choice (2026-11-25):** neither option as written: keep auto-dismiss but **15 seconds** instead of 8 ("keep it for 15 s").
- Status: done (15 s snack bar, the user's choice; next commit)
