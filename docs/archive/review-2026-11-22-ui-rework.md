# Code review 2026-11-22 (UI rework, step 17.13)

**The user's choice (2026-11-22):** apply all findings R64–R77; R72 option (a), R77 options (a)+(c). Added to wave 1: U5 (plan.md → Feature 8: remove the old-route redirects, the query builder's group toggle reads AND / OR).

Read-only review of step 17 (plan.md → Feature 8: one library page, slimmer navigation): `git diff 4dcb3d4 720f194` (4dcb3d4 = the approved design, 720f194 = `step 17.12`), backend (the three sort-only keys) and frontend (library page, `utils/library-query`, Advanced panel, add dialog, top bar, redirects), checked against `CLAUDE.md`, `docs/plan.md` (Feature 8, "As built (step 17)"), `docs/architecture.md` (Frontend, "Library page and top bar (step 17)", "Normal and full build") and the step 17 text in `docs/build-steps.md`. Nothing was changed by the review.

Test status at `720f194`: backend `./mvnw test` 580 tests, 0 failures, 5 skipped live; frontend `npm test -- --watch=false` normal 507 passed + 23 skipped, full 520 passed + 10 skipped, the architecture check and the build check green. The manual check of 17.12 (built-in browser, throwaway run, normal and full build, desktop and 375 px) is in progress.md, Session 36.

How it was checked besides reading: the Material menu's source (`node_modules/@angular/material/fesm2022/menu.mjs`, `openMenu`, the closing actions) for the hover and focus behaviour, the live app in the browser for the hover, click, keyboard and phone behaviour, and `check-build.mjs` for the full-mode markers.

Every finding has a `Status:` line for the fixers. Update it to `done (<commit>)`, `won't fix (<reason>)` or `moved to R<n>`. Commit messages: `review R<n>: <what>`. Numbering continues after R63 (the actors review).

**Layers:** docs, backend, frontend (utils, components, pages, shell), tests.
**Sizes:** S = mechanical, < 30 min; M = local design change; L = cross-cutting.

**Summary:** hidden mode holds. Nothing in the new code, requests or responses tells normal mode that something is hidden: the badge count (`GET /api/tasks?size=1`), the progress lines and the needs-input badge come from session-filtered responses, the three sort-only keys sort only what `findLive(ctx, ...)` already returned (`SearchSortOnlyKeysTest`, `HiddenModeLeakTest`), a field sort or condition on `hidden` in a normal URL is the usual "is not a known field" 400, and the build check finds no full-mode marker in the normal build (the one marker the step introduced, Material's `mat-badge-hidden`, was removed in 17.12 by an own badge). The architecture rules hold (`ArchitectureTest`, the frontend architecture check). The findings below are one real defect (R66: a hover over More steals the keyboard focus), one request-volume problem (R67), a few accessibility gaps in the search row and the bar (R65, R73, R74), structure that has grown (R70, R71, R72) and stale docs (R64).

---

## Wave 1: docs

Make the docs match the code first.
**Suggested model:** sonnet, medium effort (all findings are S).

### R64: Docs still name the removed pages and the old key-file lists
- **Files:** `docs/plan.md` 540 (Key files: "`pages/list|detail|add|trash|login|search|tasks/`", "`services/` (auth, entry, field, label, trash)"), `docs/plan.md` 511 (Build order, Watch tracking: "'continue watching' view").
- **What's wrong:** plan.md's Key files line still lists the Search page; the Watch tracking build-order line still says "continue watching" view (it is now the library's Currently watching filter). build-steps.md step 17 still reads as a plan, which is right until the archive step.
- **Fix:** edit plan.md 540 (drop `search`, name `list` as the library), plan.md 511 ("... 'continue watching' view, since step 17 the library's Currently watching filter"); leave build-steps.md for the archive step 17.15.
- **Layer:** docs · **Size:** S · **Depends on:** none
- Status: done

### R65: The brand link's accessible name does not contain its visible text on a phone
- **Files:** `frontend/src/app/app.html` 2-5, `app.scss` (the 599 px rule).
- **What's wrong:** the link has `aria-label="Movie Database, library"` while the visible text is "Movie Database" on desktop and "PMDB" at phone width (the other span is `display: none`, so its `aria-hidden` is moot). WCAG 2.5.3 (label in name): a voice-control user who says "click PMDB" gets nothing.
- **Fix:** drop the `aria-label`, keep both spans and let the visible one speak (the hidden one is `display: none`, so a screen reader reads only what is shown); if "library" is wanted, add it as `.sr-only` text after the spans. Extend the app spec: the link's text contains its name.
- **Layer:** frontend (shell) · **Size:** S · **Depends on:** none
- Status: done

---

## Wave 2: correctness and behaviour

**Suggested model:** opus, high effort (R66 touches focus handling; the others are small but change behaviour).

### R66: A mouse over More moves the keyboard focus into the menu
- **Files:** `frontend/src/app/app.ts` `hoverOpen` (`trigger.openMenu()`), `app.spec.ts`.
- **What's wrong:** Material's `openMenu()` always calls `menu.focusFirstItem('program')` (`menu.mjs`, `openMenu` → `_openMenu(true)`). So a pointer that merely passes over More while the user types in the title input, or in a form on the detail page, opens the menu and moves the focus to "Trash": the next keystroke goes nowhere and a following Enter would open Trash. The hover is meant as a pointer convenience, it must not change where the keyboard is.
- **Fix:** in `hoverOpen`, remember `document.activeElement` before `openMenu()` and give it the focus back afterwards when it was not the trigger or inside the menu (`queueMicrotask(() => previous?.focus({ preventScroll: true }))`, after Material's own focus call). Keyboard and click opening stay as they are. Specs: with a focused input, a mouse `pointerenter` on More opens the menu and the input keeps the focus; Enter on More still focuses the first item. Check in the browser (type in the title field, move the mouse over More).
- **Layer:** frontend (shell) · **Size:** S · **Depends on:** none
- Status: done. Deviation in the mechanism, same behaviour: Material focuses the first item in an `afterNextRender`, not synchronously, and focuses More again on every close, so a `queueMicrotask` restore would run too early and the close would still steal the focus. The hover open instead skips `focusFirstItem` for that one `openMenu()` call and sets `restoreFocus` false until the focus goes onto More or into the menu (no blur / focus flicker on the field).

### R67: Every query-only navigation reloads the Tasks badge
- **Files:** `frontend/src/app/app.ts` (the `NavigationEnd` subscription, the `effect`), `docs/plan.md` Feature 8 ("loaded after login and again after every navigation"), `app.spec.ts`.
- **What's wrong:** the library navigates for every filter click, page change and, debounced, every pause in typing or condition editing (the URL is its state), and each of those is a `NavigationEnd`, so each one sends `GET /api/tasks?size=1`. The count cannot have changed by a filter. The design's intent ("a quick fill, an add or an import shows up when you leave the page") is about leaving a page.
- **Fix:** reload only when the path part of the URL changes (compare `urlAfterRedirects.split(/[?#]/)[0]` with the previous one), plus after login. A closest reading of "after every navigation"; say so in plan.md "As built (step 17)". Specs: a query-only navigation sends no request, a route change does.
- **Layer:** frontend (shell) · **Size:** S · **Depends on:** none
- Status: done

### R68: A page number past the last page shows a misleading empty list
- **Files:** `frontend/src/app/pages/list/list.page.ts` (`reload`, the result handler, `emptyText`), `list.page.spec.ts`.
- **What's wrong:** `?page=9` (a bookmark, or the entries on the last page were deleted or filtered away since) answers with no items and a total of, say, 5. The page then says "Nothing here yet." (no criterion set) or "Nothing matches." while the paginator says 5 entries exist.
- **Fix:** when a response has no items, `total > 0` and `state.page > 0`, navigate (replace) to the last page that exists (`Math.ceil(total / size) - 1`). Specs: the redirect, no loop at page 0, no redirect when the list is really empty.
- **Layer:** frontend (page) · **Size:** S · **Depends on:** none
- Status: done (the last page is computed from the response's `total`, `page` and `size`; the empty response is not shown, so no empty text flashes before the redirect)

---

## Wave 3: structure of the new frontend code

These change where code lives but not what the app does. They are optional; take the ones that are worth the churn.
**Suggested model:** opus, high effort (R70, R71 move tested code and its specs).

### R70: `ListPage` has grown to seven responsibilities
- **Files:** `frontend/src/app/pages/list/list.page.ts` (496 lines), `list.page.spec.ts` (820 lines).
- **What's wrong:** the page keeps the URL ⇄ state sync (`applyUrl`, `go`, `committedQ`, `committedAdv`), the request pipeline (`requests`, `withProgress`), the title debounce, the sort choice, the Advanced panel (query, saved searches, suggestions), the add dialog (`syncAddDialog`) and the row display in one class. It works and is well covered, but each new control touches the same file.
- **Fix:** one reading: a component `components/advanced-panel` (inputs: fields, saved searches, suggestions, errors, query; outputs: the query changes, save / load / remove, label search; no services, so it fits the component rule) takes the panel's template and the saved-search glue, and `ListPage` keeps the services. The sort choice (`sortChoice`, `setSortChoice`, `setSortDir`) could move into a small component the same way. Do this only if more library controls are expected.
- **Layer:** frontend · **Size:** M · **Depends on:** none · **Needs a decision:** optional, user's call
- Status: done. Both parts: `components/advanced-panel` (the panel's template, the incomplete count and the actor picture field; the saved-search and suggestion service calls stay in `ListPage`) and `components/library-sort` (`sortChoice`, `setSortChoice`, `setSortDir` and the select's template; `ListPage.setSort(key)` navigates), each with its own spec; the list spec drives the sort through the component. The sort part was done although future-features.md lists no new library controls (the user chose all findings).

### R71: The More menu's hover and outside-click logic sits in the shell
- **Files:** `frontend/src/app/app.ts` (`hoverOpen`, `hoverLeave`, `outside`, `watchOutside`, `clickGuard`, the capture-phase listener wired in an `effect`), `app.spec.ts`.
- **What's wrong:** the shell holds a timer, two document / element listeners that are added and removed by hand and a guard that swallows a click, all for one menu. It is correct (the browser check found and fixed the hover-then-click toggle), but it is the kind of code that breaks quietly when Material changes its click handling, and it is mixed with the task badge.
- **Fix:** move the menu into `components/more-menu` (no inputs; the three links are static; the active state as an input `active`, the badge stays in the shell), with the listeners inside and its own spec, so `app.ts` keeps only the bar, the badge and Logout. Do it together with R66.
- **Layer:** frontend (shell, components) · **Size:** M · **Depends on:** R66 (same code)
- Status: done. `components/more-menu` (input `active`; the button, the menu, `HOVER_CLOSE_MS`, the hover, focus (R66 `openKeepingFocus`), outside-press and click-guard logic, its own styles since the bar's rules do not reach into a component); its spec has the menu cases of `app.spec.ts` unchanged plus `active`; the shell spec keeps the bar and the highlight on the routes. The click guard is now also removed on destroy.

---

### R78: The Library link loses its highlight when the URL has a query
- **Files:** `frontend/src/app/app.html` / `app.ts` (the Library link's `routerLinkActiveOptions` `exact: true`), `app.spec.ts`.
- **What's wrong:** found in the wave 2 browser check (coordinator added it to wave 3, 2026-11-22). `exact: true` also compares the query parameters, so `/?q=heat` (any library view with a filter, sort or page) shows no active link in the bar, although the library is open.
- **Fix:** match the path exactly and ignore the query and fragment (`{paths: 'exact', queryParams: 'ignored', fragment: 'ignored', matrixParams: 'ignored'}`); spec: the Library link is active on `/` and on `/?q=heat&filter=watching`, not on `/tasks`.
- **Layer:** frontend (shell) · **Size:** S · **Depends on:** none
- Status: done (review R78: `libraryActive` options in `app.ts`; spec in `app.spec.ts`)

---

## Wave 4: accessibility and mechanical cleanup

**Suggested model:** sonnet, medium effort.

### R73: The quick filters are labelled twice
- **Files:** `frontend/src/app/pages/list/list.page.html` (the `div.quick-filters role="group" aria-label="Quick filter"` around `mat-button-toggle-group aria-label="Quick filter"`).
- **What's wrong:** a screen reader announces "Quick filter, group" and then "Quick filter, radio group". The outer group adds nothing.
- **Fix:** remove the `role` and `aria-label` of the `div` (it stays the scroll container). Add `tabindex="0"` and an `aria-label` to the scroll container only if the toggles can't all be reached by Tab (they can; no change needed).
- **Layer:** frontend · **Size:** S · **Depends on:** none
- Status: done

### R74: Nothing announces that the list changed
- **Files:** `frontend/src/app/pages/list/list.page.html`, `list.page.ts`, `list.page.spec.ts`.
- **What's wrong:** the list filters as you type; a screen reader user hears nothing when the result changes (the paginator's "1 – 5 of 5" is not a live region). The old Search page printed "n matches"; the library has no equivalent. This is the accessibility of the search row the step asked to be reviewed: the input has a label, `type="search"` inside a `role="search"` form, Enter works, but the result is silent.
- **Fix:** a visually hidden `role="status"` (`aria-live="polite"`) element after the controls with "5 entries" / "No entries" / "1 entry", set when a response arrives (not while loading). Use the existing `.sr-only` rule (move it from `app.scss` to the global `styles.scss`). Spec: the text follows the total.
- **Layer:** frontend · **Size:** S · **Depends on:** none
- Status: done

### R75: The add dialog's content height uses `vh`
- **Files:** `frontend/src/app/pages/add/add.page.scss` (`.add-content { max-height: calc(100vh - 160px) }`), `styles.scss` (phone rule).
- **What's wrong:** on phones `100vh` is taller than the visible area while the browser's address bar is shown (and with the on-screen keyboard open), so the dialog's bottom buttons (Create, Back) can sit below the visible area until the user scrolls. The phone rule (`max-height: none` on `.add-content`, the dialog `100dvh`) covers the full-screen case, the desktop rule does not.
- **Fix:** use `100dvh` in the desktop rule (`calc(100dvh - 160px)`), keep `vh` as the fallback line before it. Check in the browser at 375 px with the keyboard (manual).
- **Layer:** frontend · **Size:** S · **Depends on:** none
- Status: done (d5bbf49; the 375 px check with the keyboard was done in wave 5 on a throwaway run in the built-in browser: the dialog opens on `+ Add` by keyboard, the focus starts in the title, Tab stays in the dialog, the steps scroll inside `mat-dialog-content`, Create, Back and the TMDB note are reachable and visible, Escape closes it and drops `add`, a keyboard save went to the entry. Found and fixed there: the phone rule `max-height: none` in `styles.scss` never applied (the component's own rule has the same specificity and comes later), so the content stopped 92 px above the bottom of the full-screen dialog; it is in `add.page.scss` now. The TMDB preview's card stayed sticky in the one-column layout (900 px and below) and covered a third of the phone dialog and the fields the keyboard focus moved to under it; it scrolls with the rows there now)

### R76: The specs reach into private members and wait on real timers
- **Files:** `frontend/src/app/pages/list/list.page.spec.ts` (`component()['addRef']`, `['suggestions']`, `['titleEntered']`), `app.spec.ts` (two real waits of `HOVER_CLOSE_MS + 80`).
- **What's wrong:** `['addRef']` and friends bypass `private` / `protected` with bracket access, which breaks silently on a rename; the hover tests spend about 0.6 s of real time.
- **Fix:** expose what the specs need as `readonly` public signals or methods (`addDialog` as a read-only getter, `suggestions` public), and use `vi.useFakeTimers` around only the timer and `await vi.advanceTimersByTimeAsync` for the menu's close (the close animation needs real timers: if that fails, keep the waits and say why in a comment).
- **Layer:** tests · **Size:** S · **Depends on:** none
- Status: done

---

## Wave 5: needs the user's decision

**Suggested model:** opus, high effort, only after the user chose.

### R72: `ListPage` depends on a page, and `pages/add` is not a route any more
- **Files:** `frontend/src/app/pages/list/list.page.ts` (`import type { AddPage, AddResult } from '../add/add.page'`, `import('../add/add.page')`), `docs/architecture.md` ("Frontend": "`pages/<name>/` one folder per route"), `frontend/scripts/check-architecture.mjs`.
- **What's wrong:** `AddPage` is a page-level class (it calls services, so it cannot be a component) that is now the content of a dialog, not a route. The architecture says one folder per route, and no rule says where a dialog's content goes; the architecture check allows a page importing a page, so nothing complains, but the next dialog with a service-calling content would copy the pattern. The step took the closest reading and noted it (architecture.md, progress.md).
- **Options:** (a) keep, and write the rule down ("a page folder may hold dialog content that is opened by another page; such a class is lazy-loaded and only imported by the opening page"); (b) a new type folder `dialogs/<name>/` for service-calling dialog content, with a check that only `pages/` import it, and move `pages/add` there; (c) a service-free `components/add-flow` driven by inputs and outputs (the page would own the calls): the biggest change, the flow has ten services calls.
- **Recommendation:** (a) now; (b) if a second dialog of this kind appears.
- **Layer:** docs, frontend · **Size:** S for (a), M for (b), L for (c) · **Needs a decision**
- Status: done (0849b08; option (a), the user's choice: the rule is in architecture.md → Frontend, "Dialog content"; `check-architecture.mjs` enforces it: only `app.routes.ts` and pages import from `pages/`, a page imports another page only lazily (`import type` / `import()`), from one page only, and never one that is a route)

### R77: Every `Entry` load evaluates the `watchStarted` subquery
- **Files:** `backend/src/main/java/com/pmdb/model/entity/Entry.java` (the `@Formula` on `watchStarted`, its getter), `SearchSortOnlyKeysTest`.
- **What's wrong:** a `@Formula` column is part of every select of the entity (lists, details, the export, similar-title checks, the tasks), not only of a search sorted by `watchStarted`. It is one correlated subquery per row on `watchthrough (entry_id)` which has the partial unique index for the IN_PROGRESS row, so it is an index lookup, and at the size of a personal library the cost is not measurable. The getter `getWatchStarted()` is unused.
- **Options:** (a) keep (the design's reading; the plan names the formula); (b) sort through a Criteria subquery in `SpecificationBuilder` / a repository fragment only when `watchStarted` is asked for (no cost for other loads, but a second sort mechanism and a harder tie-break with Spring Data's `Sort`); (c) remove the unused getter only.
- **Recommendation:** (a) plus (c): remove the getter if nothing needs it, and revisit (b) only if the library grows into the tens of thousands.
- **Layer:** backend · **Size:** S for (c) · **Needs a decision** for (b)
- Status: done (9f84d62; options (a)+(c), the user's choice: the `@Formula` stays, the unused `Entry.getWatchStarted()` is removed (no test or reflection check reads it; `SearchSortOnlyKeysTest`, `EntityMappingTest`, `FieldPlumbingTest`, `ArchitectureTest` green); (b) only if the library grows into the tens of thousands)

---

## Not findings (checked, fine)

- Hidden mode and the full build: the sort-only keys, the badge request, the list-options condition, the redirects and the saved searches add no way to tell normal mode about hidden data; the normal build has no marker (build check).
- A saved search keeps only the first sort order (`sortKeyOf`): the old Search page offered one sort too, so no saved search loses anything.
- The add dialog opens on `add=1` and replaces the history entry (opening and closing): Back leaves the library instead of toggling the dialog; documented as a closest reading.
- `GET /api/entries` has no caller in the frontend any more; the endpoint and its backend tests stay by design (plan.md).
