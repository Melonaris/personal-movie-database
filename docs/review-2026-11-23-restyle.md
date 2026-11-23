# Code review 2026-11-23 (Cinema night restyle, step 18.16)

**The user's choice (2026-11-23):** all findings, decisions as recommended, except R97: defer the More menu with `@defer (on idle)` instead (Material animations provider kept, budget kept at 500 kB).

Read-only review of step 18 (plan.md → Feature 9): `git diff 0c03ea8..cfbc4cb` (0c03ea8 = before step 18, cfbc4cb = `step 18.15`, 168 files), the backend change of 18.2 (`SimilarEntry` with `posterPath` / `status` / `watching`, `TmdbCastMemberDto.profilePath`) and the frontend (tokens, theme, motion, the new components, library, add dialog, Tasks page, the other pages), checked against `CLAUDE.md`, `docs/plan.md` (Feature 9, the parts of Features 4 and 8 it touches), `docs/architecture.md` (Frontend, "Restyle (step 18)", "Normal and full build", "Dialog content", the new-field checklist) and step 18 in `docs/build-steps.md`, plus the open items and closest readings of progress.md (Sessions 37–52). Nothing was changed by the review.

Test status at cfbc4cb: not re-run by the review. Session 52 reports `npm test -- --watch=false` green (normal 746 passed + 26 skipped, full 759 passed + 13 skipped, the architecture check and the build check passed); the backend suite was last run in 18.2 (`DuplicateCheckTest`, `CastTest`, `HiddenModeLeakTest` green). The review ran `node scripts/check-architecture.mjs` (passed, 178 files) and `node scripts/check-build.mjs` on the builds in `dist/` made with the last commit (passed: 40 normal and 40 full files, 25 only in the full build).

How it was checked besides reading: Material 22.2.7's `_animation-chunk.mjs` (`_getAnimationsState`) for R97, the HTML constraint-validation rules for R81, the contrast of every token pair the new styles use (computed with the WCAG formula, see "Not findings"), and searches for leftovers of the removed UI.

Every finding has a `Status:` line for the fixers. Update it to `done (<commit>)`, `won't fix (<reason>)` or `moved to R<n>`. Commit messages: `review R<n>: <what>`. Numbering continues after R78 (the UI rework review).

**Severity:** bug · a11y · rule · cleanup · doc · decision. **Sizes:** S = mechanical, < 30 min; M = local design change; L = cross-cutting.

**Summary:** hidden mode holds. The 18.2 backend change reads only through session-filtered queries (`findSimilarTitles(ctx, …)`, `findAllLive(ctx, …)`, `WatchthroughRepository.statuses(ctx, ids)` with `entryVisibleTo`), the hidden actor's photo path never reaches a normal answer (`HiddenModeLeakTest`), the only `.full` file step 18 touched is `item-badge` (an inline SVG instead of the `visibility_off` icon), the build check's allowlist is unchanged and green. The layer rules hold (no component imports `services/` or `pages/`, `HttpClient` only in services, every new component has its four files), there is no colour value outside `src/styles/`, every transition and animation uses the motion tokens, and every token pair in use passes AA. The findings are three real defects (R79 the quick-fill counter, R80 the narrow Add by hand form, R81 the browser's own validation blocking a bare trailer key and hiding the form's messages), a few accessibility gaps (R82–R87), small duplication (R88–R92), stale docs (R93–R95) and six decisions (R96–R101), five of them from the open items of 18.15.

---

## Wave 1: bugs and behaviour

**Suggested model:** opus, high effort (R79 is the quick-fill flow, R81 touches the add dialog's forms).

### R79: Quick fill shows "Task 1 of 1" with a full track while that task is still open (open item 1)
- **Where:** `frontend/src/app/pages/tasks/tasks.page.html` 65–71 (`Task {{ position()! + 1 }} of {{ fillTotal() }}`, `[value]="position()! + 1"`, `[max]="fillTotal()"`), `tasks.page.ts` 100 (`fillTotal.set(inbox.total)`), 184; `tasks.page.spec.ts` 142–165 (pins the behaviour).
- **What's wrong:** `fillTotal` is the number of tasks still open, which shrinks with every saved task, and `position` stays 0 while every task is answered. With three tasks the screen reads "Task 1 of 3", "Task 1 of 2", "Task 1 of 1"; the last one shows a full track although nothing of it is saved yet. Session 49's closest reading (position + 1 of the open tasks) produces it.
- **Why it matters:** plan.md Feature 9 says the track "fills as you advance"; a full track and "1 of 1" read as done, and the number never counts up.
- **Fix:** count what was handled in this run: `handled` (saved or skipped, reset by `startQuickFill`), shown as "Task {handled + 1} of {handled + fillTotal() − position()}", the track's `value` = `handled` and `max` = the same total, so it starts empty and is full only at the end text. Update the spec: three tasks saved in a row read 1 / 2 / 3 of 3 with values 0 / 1 / 2; a skip keeps the total; the end shows no track.
- **Severity:** bug · **Size:** S · **Decision:** no (follows the plan's wording)
- Status: done (`review R79: quick fill counts the tasks handled in this run`)

### R80: Add by hand rows end well before the dialog's right edge (open item 2)
- **Where:** `frontend/src/app/components/entry-form/entry-form.component.scss` 6 (`.entry-form { max-width: 720px; }`); the dialog is 960 px wide (`pages/list/list.page.ts` 476), the Check step's rows have no such limit.
- **What's wrong:** the entry form caps itself at 720 px, so in the add dialog its rows (and Cancel · Create) stop about 120 to 190 px before the edge, while the Check rows use the whole width. The cap was meant for the entry page.
- **Why it matters:** the plan's "same row style" as Check; the two create paths look different in the same dialog.
- **Fix:** drop `max-width` from `.entry-form` and set it where the form is a page block: the detail page's and the Tasks page's host of `app-entry-form` (`app-entry-form { display: block; max-width: 720px; }` in `detail.page.scss` / `tasks.page.scss`). Check at 1280 px and 375 px (manual or the next throwaway run).
- **Severity:** bug (layout) · **Size:** S · **Decision:** no
- Status: done (`review R80: the entry form's width cap moves to the page hosts`; checked on a throwaway run: Add by hand's form fills the dialog's pane at 1280 px (897 of 897 px) and at 375 px with no sideways scroll, the entry page's edit form is 720 px)

### R81: The browser's own form validation blocks a bare trailer key and hides the forms' messages
- **Where:** `<form>` without `novalidate` in `components/tmdb-check/tmdb-check.component.html` 1 and `components/entry-form/entry-form.component.html` 1 (no `FormsModule`, so Angular adds no `novalidate`); the constraints `type="url"` in `components/trailer-input/trailer-input.component.html` 8, `[attr.min]` / `[attr.max]` in `components/value-or-unknown/value-or-unknown.component.html` 75–76, `min="1"` in `components/start-progress/start-progress.component.html` 8 and 24.
- **What's wrong:** a submit button runs the browser's interactive validation before `(submit)`. `type="url"` refuses anything without a scheme, but the trailer rule (`utils/trailer-link.ts`) accepts a bare video key and a link without `https://`: such a value can't be saved with Next (Check), Create (Add by hand) or Save (entry page, quick fill). A rating of 11 or a season of 0 gets the browser's bubble ("Value must be …") instead of the message under the row, and on a taken row nothing explains it. Session 48 noted the `min=1` case as a closest reading; the `type="url"` case dates from step 16 (`trailer-input` had `type="url"` then too) and now also hits the Check step. Confirmed from the HTML rules; not tried in the browser (jsdom specs call `submit()` directly, so they never see it).
- **Why it matters:** a value the app accepts can't be submitted; errors are meant to sit under their rows (plan.md Feature 9, Check "errors under their rows").
- **Fix:** `novalidate` on both forms (keeps `type`, `min`, `max`, `inputmode` for the keyboard and the spinner). Specs: the forms have `noValidate`; a bare key in the trailer row is sent as the key (already true through `submit()`). Check in the browser: a bare key, rating 11 and season 0 show the form's own messages.
- **Severity:** bug · **Size:** S · **Decision:** no
- Status: done (`review R81: novalidate on the Check step's and the entry form's forms`; jsdom runs the interactive validation on a submit button's click, so the new specs fail without `novalidate`; checked on a throwaway run: Add by hand saved a bare key, rating 11 and season 0 showed the form's messages under their rows)

---

## Wave 2: accessibility

**Suggested model:** opus, medium effort (R85 changes the add dialog's Title and Check structure; the rest is small).

### R82: A taken (flat) input shows a 1 px dotted outline instead of the focus ring
- **Where:** `frontend/src/styles.scss` 216–219 (`.pmdb-input.flat:focus-visible { box-shadow: none; outline: 1px dotted var(--pmdb-text-muted); }`).
- **What's wrong:** every taken value of the Check step is a read-only input in the tab order (Title, Original title, Release date, …), and its focus is a thin dotted muted outline, while everything else gets the solid 2 px amber ring (18.14 fixed the ring for exactly this reason).
- **Why it matters:** plan.md "Focus ring everywhere"; a keyboard walk through Check spends most stops on these inputs.
- **Fix:** give `.flat:focus-visible` the normal `box-shadow: var(--pmdb-focus-ring)` (a box shadow changes no size, so the no-shift rule holds) and drop the outline (forced colours already get the global `Highlight` outline).
- **Severity:** a11y · **Size:** S · **Decision:** no
- Status: done (`review R82: a taken input gets the normal focus ring`; global CSS, no spec: jsdom applies no global styles, verified by the build)

### R83: Every row's Unknown tick is named only "Unknown"
- **Where:** `components/value-or-unknown/value-or-unknown.component.html` 90–98, `components/trailer-input/trailer-input.component.html` 25–33.
- **What's wrong:** in the Check step, Add by hand, the edit form and the quick fill each row has a check box whose name is "Unknown"; in an `inline` row the field's visible label is a plain `span` of the row, not linked to anything. A screen reader user tabbing through hears "Unknown, check box" a dozen times without the field.
- **Why it matters:** WCAG 2.4.6 / 1.3.1 (labels describe the purpose); the rows were introduced in 18.9 / 18.11 (before, the check box sat under a labelled form field).
- **Fix:** keep the visible "Unknown" and add the field for screen readers: `Unknown<span class="sr-only"> {{ f.label }}</span>` (the name starts with the visible text, so label-in-name holds). Spec: the tick's accessible name contains the field label.
- **Severity:** a11y · **Size:** S · **Decision:** no
- Status: done (`review R83: the Unknown tick is named with its field`)

### R84: The cast's character text area lost its visible label
- **Where:** `components/cast-picker/cast-picker.component.html` 25–35.
- **What's wrong:** 18.9 replaced the "Character" `mat-form-field` by a plain one-line text area with only `aria-label="Character of <name>"`; an empty character (TMDB has none, or the user cleared it) is an unlabelled box next to "Attach" and "Voice".
- **Why it matters:** WCAG 3.3.2 (labels or instructions); sighted users can't tell what the box is for.
- **Fix:** `placeholder="Character"` (the placeholder token is 4.6:1 or more on the inset background) and keep the `aria-label`. Spec: the placeholder.
- **Severity:** a11y · **Size:** S · **Decision:** no
- Status: done (`review R84: the cast's character box shows "Character" as placeholder`)

### R85: The duplicate note and the strong warning are live regions inserted together with their text (plausible)
- **Where:** `components/similar-entries/similar-entries.component.html` 1 (`role="status"` on the note itself), rendered only when there are matches: `pages/add/add.page.html` 44–48 (Title step) and 124–133 (Check).
- **What's wrong:** a live region announces changes inside it; one that enters the DOM already filled is announced inconsistently (often not at all with NVDA / JAWS). On the Title step the focus stays on the button whose text changes to "This is a new entry", so a screen reader user may not learn that duplicates exist. Not checked with a screen reader, hence "plausible". (The strong warning sits right after the Check heading that gets the focus, so it is read next anyway; the result count of the library already uses a permanent region, review R74.)
- **Why it matters:** the note is the reason the button changed; plan.md asks `role="status"` for the warnings.
- **Fix:** a permanent `<div role="status">` in the Title step that the note is rendered into (and `similar-entries` without its own role), the same for the Check step's warning slot. Spec: the region exists before the check answers and contains the note afterwards.
- **Severity:** a11y · **Size:** S · **Decision:** no
- Status: done (`review R85: the duplicate note and the strong warning render into permanent live regions`; the Check step's data and its TMDB id check load together (forkJoin), so that region enters with the step, right under the focused heading)

### R86: After a refused Next / Create the focus stays on the button, far below the first error
- **Where:** `components/tmdb-check/tmdb-check.component.ts` 360–362 and `components/entry-form/entry-form.component.ts` 230 (`localErrors.set(errors)`, then `return false`).
- **What's wrong:** the Check step and Add by hand are long; a refused Next shows the errors under rows that may be scrolled out of view, and nothing moves the focus or the view there (each error is `role="alert"`, so several alerts fire at once).
- **Why it matters:** keyboard and screen-magnifier users don't see what to fix (WCAG 3.3.1 is met by the texts; this is the usability side).
- **Fix:** after a refused submit focus the first row with an error (its input, or the row's first focusable element) with `preventScroll: false`. Spec: the focus lands in the first invalid row.
- **Severity:** a11y · **Size:** S · **Decision:** no
- Status: done (`review R86: a refused Next / Create focuses the first row with an error`; `utils/first-error-focus.ts`, also covers Save of the edit form and the quick fill)

### R87: The genre combobox points `aria-controls` at a list that is not in the DOM
- **Where:** `components/label-chips/label-chips.component.html` 28.
- **What's wrong:** `aria-controls` is always `<id>-list`, but the listbox exists only while `expanded()`.
- **Why it matters:** a dangling IDREF (axe "aria-valid-attr-value"); harmless to most readers, noise in audits.
- **Fix:** `[attr.aria-controls]="expanded() ? id + '-list' : null"`; spec.
- **Severity:** a11y · **Size:** S · **Decision:** no
- Status: done (`review R87: the genre combobox names its list only while it is open`)

---

## Wave 3: rules, cleanup and simplification

**Suggested model:** sonnet, medium effort (all mechanical).

### R88: Opening or closing the add dialog or the Advanced panel reloads the list
- **Where:** `pages/list/list.page.ts` 308 (`if (first || !sameExceptView(previous, next)) this.reload();`), `utils/library-query.ts` 292 (`sameExceptView` compares every state property but `view`).
- **What's wrong:** `add` and `panel` change no request (`libraryRequest` reads neither), but a change of either sends `POST /api/entries/search` again (and `GET /api/continue-watching` with a series being watched). Older than step 18 (step 17 reloaded on every URL), but 18.6 added the comparison that can skip it.
- **Why it matters:** two needless requests per dialog open / close; the list may jump under the closing dialog.
- **Fix:** `sameRequest(a, b)`: everything but `view`, `panel` and `add` (rename `sameExceptView`); specs: opening the dialog and the panel send no search.
- **Severity:** cleanup · **Size:** S · **Decision:** no
- Status: applied (sameRequest ignores view, panel and add)

### R89: Three copies of the reduced-motion query
- **Where:** `pages/add/add.page.ts` 51–58, `components/segmented-control/segmented-control.component.ts` 46–49, `app.config.ts` 25–29.
- **What's wrong:** the same `matchMedia('(prefers-reduced-motion: reduce)')` guard three times (one fewer if R97 drops the provider).
- **Fix:** `utils/motion.ts` `prefersReducedMotion(view = globalThis.window)`; the callers use it; one spec.
- **Severity:** cleanup · **Size:** S · **Decision:** no
- Status: applied (utils/motion.ts prefersReducedMotion; app.config keeps the provider, R97 defers the More menu instead)

### R90: "Movie · 1995" is built in four places, the status words in two
- **Where:** `components/library-item/library-item.component.ts` 76, `components/similar-entries/similar-entries.component.ts` 29 and 34–43 (`strongDetails`: Watchlist / Watching / Watched), `components/entry-card/entry-card.component.ts` 49, `pages/import/import.page.ts` 100; `components/status-pill/status-pill.component.ts` 7 (`PILL_TEXT`).
- **Fix:** `utils/field-format.ts` `typeYearText(type, year?)` used by all four; `strongDetails` takes its word from `PILL_TEXT` (the pill's status chosen as in `library-item`: Watching for a running watchthrough, else Watchlist / Watched). Specs follow.
- **Severity:** cleanup · **Size:** S · **Decision:** no
- Status: applied (typeYearText in utils/field-format.ts; strongDetails takes its words from PILL_TEXT)

### R91: The add flow's status choice lives in the entry form's component file
- **Where:** `components/entry-form/entry-form.component.ts` 23–38 (`CheckStatus`, `STATUS_OPTIONS`, `statusOptionsFor`), imported by `components/tmdb-check/tmdb-check.component.ts` 17 (which also holds `STATUS_PILL`, 29).
- **What's wrong:** a component imports constants from another component's file; the Check step depends on the entry form for a pure mapping. `utils/library-query.ts` shows the pattern for the library's options (`QUICK_FILTERS`, `VIEW_OPTIONS`).
- **Fix:** move `CheckStatus`, `STATUS_OPTIONS`, `statusOptionsFor` and `STATUS_PILL` to a util (e.g. `utils/add-status.ts`, options typed structurally like `VIEW_OPTIONS`), with their spec cases.
- **Severity:** rule (structure) · **Size:** S · **Decision:** no
- Status: applied (utils/add-status.ts)

### R92: `clipped-text` measures on every window resize as well as through its `ResizeObserver`
- **Where:** `components/clipped-text/clipped-text.component.ts` 25 (`host: { '(window:resize)': 'measure()' }`).
- **What's wrong:** the observer on the host already fires when the box changes width (which a window resize causes); the window listener adds one more layout read per title on every resize event (up to 100 rows plus the Tasks list).
- **Fix:** listen to the window only where `ResizeObserver` is missing; the spec's resize case moves to the observer. (The segmented control has the same pair; there the natural widths don't depend on the window either, so its window listener can go too: plausible, check the pill after a zoom.)
- **Severity:** cleanup · **Size:** S · **Decision:** no
- Status: applied (the window's resize listener only where there is no ResizeObserver, in clipped-text and the segmented control)

---

## Wave 4: docs

**Suggested model:** sonnet, medium effort. Can be folded into 18.18 (docs as built), which rewrites the same sections.

### R93: architecture.md still describes the pre-18 widgets in places
- **Where and what:** 215 and 226 name `tmdb-preview` (now `tmdb-check`); 226 says `trailer-input` has "Material's fixed subscript space" and is "never 'unknown'" (now a plain input with `offerUnknown`) and calls `trailer-dialog` "the app's only Material dialog" (the add dialog is one since step 17); 277 lists "list, continue, tasks, trash, export" (the continue page is gone); 295 "Being built: … the rest is planned"; 310 says `tmdb-check` has the old preview's output `saved`, "Watching `present: false` until 18.10" and a cast-photo popover "absolute, below the button" (18.14 made it `position: fixed`, as 300 already says); the new-field checklist item 7 (363) says "the card in `components/tmdb-preview`" (now: the Check rows come from `/api/fields`; the Preview card `tmdb-check.card` / `entry-card` / `add-preview` only if it should show the field).
- **Fix:** correct these lines (18.18 removes the "planned" marks anyway).
- **Severity:** doc · **Size:** S · **Decision:** no
- Status: done (`review R93: architecture.md names the built widgets`)

### R94: plan.md Feature 9 promises a seasons check Add by hand can't do
- **Where:** `docs/plan.md` 555 ("validated … against the known seasons …: the Check step's seasons when its switch is on, **Add by hand's seasons when entered**"; Add by hand has no seasons input, so only whole numbers are checked: session 48, closest reading 1), 555 again ("Validated like the watchthrough panel's progress (whole numbers from 1 …)": the panel allows season 0, see R96), 665 "(step 18, planned)", 689 (the hand-run walk "through the TMDB preview"), 524 (`MATERIAL_ANIMATIONS`, depends on R97).
- **Fix:** say what was built (Add by hand: numbers only); the rest with 18.18.
- **Severity:** doc · **Size:** S · **Decision:** no
- Status: done (`review R94: plan.md says what was built`)

### R95: Running the normal and the full dev server at once gives a blank page (open item 5)
- **Where:** `docs/commands.md` 28–30 (both servers "on 4200"), CLAUDE.md "Commands" (owned by the coordinator).
- **What's wrong:** two `ng serve` at once (on different ports) share the Vite dependency cache under `.angular/cache` and break each other ("504 Outdated Optimize Dep", a blank page; session 52). Not a step 18 code change; the docs don't warn.
- **Fix:** one line in commands.md: run one dev server at a time (stop one before starting the other; a blank page after switching: restart it). A separate cache per configuration was not tried (plausible, not verified).
- **Severity:** doc · **Size:** S · **Decision:** no
- Status: done (`review R95: one dev server at a time`; also one line in CLAUDE.md, the user approved)

---

## Wave 5: needs the user's decision

Each with the recommended option first. After the answers they are applied with the model given per finding.

### R96: Season 0 (specials) is refused when adding with Watching (open item 6)
- **Where:** `utils/watch-format.ts` 88 (`season < 1`), `components/start-progress/start-progress.component.html` 8 (`min="1"`); the watchthrough panel allows 0 (`watchthrough-panel.component.html` 12, `progressProblem` "Season must be 0 or more"); the backend's start call takes 0 too (`SeasonRules.checkProgress` refuses only `season < 0`).
- **Options:** (a) allow season 0 exactly like the panel (`startProgressOf` hands both numbers to `progressProblem`; `min="0"` for the season; the plan's "whole numbers from 1" becomes "like the watchthrough panel"); (b) keep 1 as the lowest season when adding (specials are started on the entry page) and fix the plan's wording only.
- **Recommendation:** (a): one rule for both places, and the plan already says "validated like the watchthrough panel's progress".
- **Severity:** decision · **Size:** S · **Model:** sonnet, medium
- Status: done (2d73a61; option (a), the user's choice: `startProgressOf` hands both numbers to `progressProblem`, season `min="0"`, plan.md wording)

### R97: The initial bundle is 524.7 kB, over the 500 kB warning budget (open item 4)
- **Where:** `app.config.ts` 4 and 21–36 (`MATERIAL_ANIMATIONS` from `@angular/material/core`), `angular.json` 39–44 (budget), `app.config.spec.ts`; docs: plan.md 524, architecture.md "Restyle (step 18)" styles bullet, `styles/_motion.scss` 5–6.
- **What's wrong:** importing the token from `@angular/material/core` pulled Material's shared option / pseudo-checkbox code into the initial chunk (session 40: 519.6 kB right after adding it; step 17.12 had brought it under 500 kB). The provider adds nothing: Material 22.2.7's `_getAnimationsState` already returns `reduced-motion` (animations off) when `(prefers-reduced-motion)` matches, read once like the app's factory.
- **Options:** (a) drop the provider and its spec, and say in the docs that Material switches its animations off under reduced motion by itself (the motion tokens cover the app's own effects); (b) keep it and raise the warning budget to 550 kB.
- **Recommendation:** (a).
- **Severity:** decision · **Size:** S · **Model:** sonnet, medium
- Status: applied with the user's alternative (0d0611b; not (a) or (b)): `MATERIAL_ANIMATIONS` and the 500 kB budget kept, the More menu loaded with `@defer (on idle; on hover; on interaction)` behind a stand-in that looks the same and hands its hover / focus / click over (`MoreStart`); initial 524.65 → 449.26 kB, no warning

### R98: The full build's "Only hidden" switch is not kept in the URL (open item 3)
- **Where:** `components/list-options/list-options.component.full.ts` (`onlyHidden` signal, `changed` → `ListPage.options`), plan.md Feature 8 ("the list options' extra conditions (not part of the URL)").
- **What's wrong:** older than step 18 and as designed, but it is the one library filter that a reload, back / forward or a bookmark loses, and it resets when you come back from an entry.
- **Options:** (a) leave it (by design; shared code can't name it); (b) a neutral slot state in the URL, e.g. `opt=<string>` that `ListPage` only passes through to `app-list-options` (`state` input) and back (`changed` emits the conditions and the state); the stand-in ignores it, the full file reads `opt=1` as Only hidden. The parameter name and value must carry no marker word; `HiddenModeLeakTest` / the build check unchanged, a normal session's `opt` does nothing.
- **Recommendation:** (a) unless it bothers in use; (b) is M-sized and touches the slot API in both files.
- **Severity:** decision · **Size:** M for (b) · **Model:** opus, high (full / normal separation)
- Status: left as designed (user's choice, option (a))

### R99: The full build's switches are still Material slide toggles
- **Where:** `components/list-options/list-options.component.full.*` (Only hidden), `components/entry-options/entry-options.component.full.*` (the hide toggle, also in the Check step next to the take switches), `components/person-options/person-options.component.full.*` (an actor's Hidden); session 50 left them on purpose.
- **What's wrong:** every other on / off control is `app-toggle-switch` since 18.9 / 18.13; in the full build the Check step shows two switch styles in one form. (Material's slide toggle is fine there: the normal build never contains these files.)
- **Options:** (a) use `app-toggle-switch` in the three `.full` files (visible text as its content, the name containing it), their specs in the full variant; (b) leave them.
- **Recommendation:** (a), small and only in `.full` files.
- **Severity:** decision · **Size:** S · **Model:** opus, medium (full files)
- Status: done (cc4867c; option (a), the user's choice: `app-toggle-switch` in the three `.full` files, specs in the full variant, normal build untouched)

### R100: The trailer's Unknown tick now also shows in the edit form and the quick fill
- **Where:** `components/entry-form/entry-form.component.html` (`[offerUnknown]="f.supportsUnknown"` for every mode), session 48 closest reading 2.
- **What's wrong:** plan.md says the entry page's form keeps its behaviour; before 18.11 the trailer had no Unknown tick outside the add flow. The backend supports it, and the tick keeps every row's slot aligned.
- **Options:** (a) keep it and say so in plan.md Feature 9 "As built"; (b) offer it only when creating (`offerUnknown` = `creating() && f.supportsUnknown`, with an empty slot otherwise).
- **Recommendation:** (a): consistent rows, and Unknown is a valid trailer state everywhere else.
- **Severity:** decision · **Size:** S · **Model:** sonnet, medium
- Status: done (585b6af; option (a), the user's choice: the tick stays in every mode; plan.md Feature 9 "As built (step 18)" says so, the outdated step 16 line fixed)

### R101: `GET /api/tasks` still counts every task field on every call, but no screen shows the counts
- **Where:** backend `TaskService` (one count query per task field per request, step 7 review note 2), callers: the Tasks page (inbox), each quick-fill step (`size=1`) and the badge after every path change.
- **What's wrong:** 18.12 removed the only UI of the per-field counts (plan.md: "backend untouched"), so 7 count queries per call serve nothing now.
- **Options:** (a) leave it (a personal library, cheap enough; the API stays as designed); (b) a `counts=false` parameter the frontend sends (badge, quick fill, inbox), default true; (c) drop the counts and `field` from API and model (an API change; the backend tests of them go).
- **Recommendation:** (a) for now; (b) if the badge's extra queries ever matter. Any change keeps the counts session-filtered (`HiddenModeLeakTest` covers `/api/tasks`).
- **Severity:** decision · **Size:** S (b), M (c) · **Model:** opus, medium (backend, hidden-mode counts)
- Status: left as is (user's choice, option (a))

---

## Closest readings in progress.md (no finding, listed for the user's look)
Checked and fine as built, unless the user wants otherwise: the "URL wins" reading of the stored view (18.6, 1); a URL with `type=movie&filter=watching` is left alone (no option, no pill, an empty list; the user's "no handling" decision); the Check step's "Take from TMDB" as a column header (18.9, 1); a taken number or date shown formatted in the same input (18.9, 2); the strong warning's button stroked because Next is the primary (18.9, 10); Preview's Seasons line "Unknown" with the seasons switch off (18.10, 4); the start note only from the navigation state, gone after a reload (18.10, 5); `offstage` as `display: none` (18.10, 6); the quick-fill title wrapping (18.12, 3); the edit form's status as the plain select (18.11, 3).

## Not findings (checked, fine)
- **Hidden mode, 18.2:** `posterPath` / `status` come from the trigram projection (`findSimilarTitles(ctx, …)`) and `findAllLive(ctx, sameTmdbId, …)`; `watching` from `WatchthroughRepository.statuses(ctx, ids)` (`entryVisibleTo`, empty ids return early); `FullSimilarEntryResponse` keeps the normal components in order plus `hidden`. `DuplicateCheckTest` covers both paths and modes (a hidden series being watched is never found in normal mode); `HiddenModeLeakTest` asserts Pacino's photo path is absent from the normal preview and diff. The import preview's duplicates get the same session-filtered values.
- **Normal / full separation:** only `item-badge.component.full.*` changed among the `.full` files; no marker word in new shared names (`collapsed`, `offstage`, `sr-only`, `inert`, `visibility: hidden` under the existing allowlist entry); `check-build.mjs`, `angular.json` and the tsconfigs unchanged by step 18; the build check passed on the current builds.
- **Layer rules:** no component imports `services/` or `pages/`; `BreakpointObserver` and `matchMedia` in components are CDK / browser, not API; `tmdb-check` uses `viewChild(EntryOptionsComponent).addTo` like the entry form (step 12 note 2, accepted); every new component and page folder has `.ts`, `.html`, `.scss`, `.spec.ts`.
- **Colour and motion:** no colour value in any `.scss`, template or `.ts` outside `src/styles/` (also no inline colour styles); every `transition` / `animation` uses `--pmdb-motion-*` / `--pmdb-delay-*` (literal `ease` easings only, harmless at 0 ms); the JS timers (`COLLAPSE_MS`, `WARNING_COLLAPSE_MS`) are skipped under reduced motion.
- **Contrast** (computed for the pairs the new styles use): secondary text on the duplicate / strong notes 6.4 / 6.8, amber on them 8.8 / 9.4; error text on dialog / page 10.2 / 10.9; muted text on dialog / control / page / menu 5.0 / 4.8 / 5.4 / 4.65; placeholder on dialog / page / control 4.8 / 5.2 / 4.6; amber on the missing-field chip 8.4; the editable input border 3.1 to 3.4; amber on the menu hover 7.6. All pass AA (text 4.5:1, non-text 3:1). Forced colours were not run in a browser (no emulation in the pane); the `forced-colors` blocks were read and look complete.
- **Leftovers:** no `MatButtonToggle`, no `tmdb-preview` in code (the `.tmdb-preview` class of `person-picture` is D3's TMDB photo preview), no filter-bar code on the Tasks page (`TaskService.field` and `TaskInbox.fields` stay on purpose), `hasOpenTask` / `describeEntry` gone; the icon check covers literal icon names and the `icon:` options (the only bound icon is the segmented control's `{{ o.icon }}`, fed by checked `icon:` options).
- **Specs:** the cases build-steps.md names for 18.4–18.12 exist and test behaviour (submit results, emitted requests, the DOM node identity for "switching keeps the same input", fake timers for the collapses), in both variants where a slot is involved.
