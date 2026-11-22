# Prompt: UI restyle ("Cinema night": dark theme, poster cards, sliding controls, reworked add flow)

Paste everything below the line into a new session in this repo.

---

You are the coordinator for a visual and interaction rework of the Personal Movie Database frontend: **a dark "Cinema night" theme with one amber accent, a list/card switch on the library, sliding segmented controls, a reworked add dialog (Check and Preview as separate steps) and a slimmer Tasks page**. Follow `CLAUDE.md` exactly (coordinator loop, one subagent per step, working rules, commits). Read first: `CLAUDE.md`, `docs/plan.md` (Feature 8: the library page and top bar, as built in step 17; Feature 4 "Add flow"; the tasks and refresh sections), `docs/architecture.md` (the frontend part, especially "Normal and full build" and "Library page and top bar (step 17)"), and `docs/progress.md`. Look at the current code before designing: `frontend/src/app/app.*`, `styles.scss` and the Material theme, `pages/list`, `pages/add`, `pages/tasks`, `pages/refresh`, `components/` (`more-menu`, `advanced-panel`, `library-sort`, `entry-card`, `tmdb-results`, `tmdb-preview`, `tmdb-diff`, `similar-entries`, `cast-picker`, `label-chips`, `value-or-unknown`, `trailer-input`, `list-options`, `item-badge`).

This is a frontend change. It must keep every feature and behaviour unless this prompt says otherwise. Backend changes only where listed under "Needs the backend" and follow all backend rules including hidden mode.

## Goal

The app looks like a cinema library instead of a plain Material demo: dark, warm, with posters, and with smooth but quick transitions. Nothing is lost.

## Look: tokens (define them once as CSS custom properties and a Material theme; no scattered hex values)

Palette (values from the approved mockups):
- Page `#11131a`; bar and raised surfaces `#171a23`; input and control background `#1b1e28`; deeper inset (inputs inside dialogs) `#11131a`; dialog `#171a23` on a dimmed `#0b0c11` backdrop.
- Borders `#262a36` (hairline), `#2b3040` (controls), hover/active `#3a3220` (warm), menu border `#2e3342`.
- Text `#e8e6df` / `#f3f1ea` (titles), secondary `#a9a69c`, muted `#8d8a80`, placeholder `#6f6c63`.
- **Accent amber `#f5b942`**, text on amber `#2a1c00`, progress gradient `#f5b942` to `#ff8a3d`, amber glow `rgba(245,185,66,.15)` (focus ring, 3 px) and `rgba(245,185,66,.35)` (button hover shadow).
- Status pills: Watching bg `#3a2f12` text `#f5b942`; Watchlist bg `#23283a` text `#9fb3ff`; (Watched: no pill in the library, `#16301f` / `#7fd6a0` only in the add preview card).
- Notes: duplicate warning bg `#2a2312` border `#4a3c17` text `#f0d9a6`; strong warning (same TMDB title) bg `#2e1a12` border `#5a2e1a` text `#ffc4a8`; error bg `#2e1616` border `#5a2424` text `#ffb3b3`; menu bg `#1d212c`, item hover `#2a2f3d` with amber text.
- Radii: controls 10 px (inputs in dense forms 7 to 9 px), cards 12 px, dialog 14 to 16 px, pills 999 px. Serif is not used.
- Two weights only (400 and 500). Sentence case everywhere. Icons stay Material Symbols (outlined).
- Dark only (decision U6 below). Check contrast (WCAG AA) for every text/background pair, including the placeholder and the amber on dark.

Poster placeholders: an entry without a TMDB poster gets a dark gradient with its initials (the mockups use `linear-gradient(160deg, <colour>, <darker>)`; derive the colour deterministically from the title so it is stable).

## Look: effects and transitions (quick, 150 to 350 ms, respect `prefers-reduced-motion`: then no movement, only instant state changes)

- **Sliding segmented control** (one reusable component, used for the quick filter All / Watchlist / Watching / Watched, the list/card view switch, the Movie/Series choice in the add flow, and the entry status choice): an amber pill slides under the active label, `left`/`width` transition about 320 ms `cubic-bezier(.3,1.4,.5,1)`, active label text `#2a1c00`. Keyboard: a radio group (arrow keys move, Home/End). Replaces the Material button-toggle groups.
- Nav links: colour fades, active link amber with a 2 px amber underline; Tasks badge amber pill with dark text.
- More menu: fades and scales in (about 180 ms, from `translateY(-6px) scale(.97)`), keeps the hover + click + keyboard behaviour of step 17 (do not regress R66: hover must not steal focus).
- Search input: border turns amber with the soft glow on hover and focus. Primary Add button: lifts 1 px with an amber shadow on hover. One primary button per view.
- Library results: changing the filter or the view fades the results out and in (about 180 ms, `opacity` + 6 px `translateY`).
- List rows: slide 4 px right on hover, border turns warm. Cards: lift 5 px on hover with a deep shadow and a faint amber ring.
- Dialog: opens with a short fade-and-rise (about 300 ms); steps change with a short horizontal slide/fade; the step indicator is a slim 4-segment amber bar with the step labels below it.
- Warning banner dismissal: collapses (height and opacity, about 300 ms) and stays gone.
- Quick fill: a thin amber progress track that fills as you advance; a check mark pops in at the end.

## Library page

Keep everything from step 17 and change:
1. **Quick filter** is the sliding control with the order **All · Watchlist · Watching · Watched** ("Watching" replaces "Currently watching" in label and URL value; the URL value `watching` already exists). The default sort for Watching stays "Recently started".
2. **List/card switch** on the right of the filter row: a compact sliding toggle (icon only: list, grid; `aria-label`s "List view" / "Card view"). The choice is kept in the URL (`view=cards`; list is the default and not written) and also remembered per browser (localStorage, wrapped in try/catch; the URL wins).
3. **List view** (rows): poster thumbnail (46 x 68), title on one line cut with "…" (full title in a Material tooltip, shown only when actually cut, also on keyboard focus), the rating right-aligned on the title line (star icon + number, amber; nothing when there is none), second line: type and year, for a series being watched also the episode ("S2E5 of 10"), with the status pill right-aligned on that line (pills only for Watchlist and Watching; **Watched shows no pill**), the progress bar (4 px, gradient) below for series being watched. Give the rating and the pill clear room (gap of 16 px or more; the first mockup felt cramped).
4. **Card view**: a grid (`repeat(auto-fill, minmax(140px, 1fr))`, 14 px gap) so several cards sit side by side. Card: poster (170 px high) with the status pill top left and the **rating top right as a number with a star on a translucent dark background** (`rgba(10,11,16,.55)`, 7 px radius); below it the title (one line, ellipsis, tooltip), then "Series · 2022" on a second line and the episode ("S2E5 of 10") on a third line, and the **progress bar pinned to the bottom of the card** (cards in a row stay aligned). No pill for Watched.
5. **"Needs input" badge is removed** from the library rows and cards (the Tasks page is the place for it). Remove the code, its spec cases and the `fieldStates`/`needsInput` helper if nothing else uses it.
6. Everything else (title search, Advanced panel and "Advanced · n", type, sort, list options slot, paging, empty states, the result-count live region, URL state, add dialog trigger) keeps working. Remove the Type select if the Movie/Series choice is better as a second sliding control? **No: keep the Type select as it is** unless I say otherwise.

## Add dialog (Material dialog over the library, full screen at phone width, as today)

Restyle every screen, keeping the flow's behaviour, and change the structure as follows. Steps in the indicator: **1 Title · 2 TMDB · 3 Check · 4 Preview**.
1. **Title**: sliding Movie/Series control, a title input, "Add by hand" and "Next" (the page's one primary button). A **possible-duplicate note** (similar titles; each with a small poster, title, type and year, an "Open it" link) shows under the input; the button then reads "This is a new entry".
2. **TMDB**: results as a grid of poster cards (4 across on desktop), title, year; the picked one gets an amber outline; indeterminate amber loading bar; the TMDB attribution stays; "Back" and "Skip TMDB". **TMDB not reachable**: the error note with "Try again", "Add by hand" and "Back".
3. **Check** (new meaning: this is where you accept TMDB's data or write your own; it replaces today's data screen, and the "same TMDB id" warning is no longer its own step): the **strong warning note** ("You already have this TMDB title: <title> (year, status)", "Open it") appears at the top only when there is a match, with a button "This is a new entry"; clicking it dismisses the note (collapse animation) and it stays dismissed when going back and forth.
   - One row per field with a hairline between rows (rows have no box of their own; **inputs have one thin border, smaller (30 px high), never a bordered box inside a bordered box**). Row layout is a fixed grid: label (96 px) · value cell · "Take from TMDB" switch (128 px). **Switching a row off must not change its size or move anything**: while on, the value is shown in a flat read-only input that looks like text (transparent border); switched off, the same input gets its border, becomes editable and shows TMDB's value as the **placeholder**. An **"Unknown" tick** has its own reserved slot at the right end of the value cell (hidden but space-keeping while the switch is on); ticking it clears and disables the input and shows "Unknown".
   - Status: the sliding control **Watchlist · Watched · Watching**, **Watchlist by default** (see decision U7 about Watching).
   - Release date is written in full ("15 December 1995", not "15 Dec").
   - Genres: an input with suggestions while typing (existing genres plus TMDB's), chips for the chosen ones (removable; Backspace removes the last); the suggestion list **closes on Escape, on blur and on a click elsewhere**. Genres from TMDB are prefilled.
   - Trailer: **prefilled with TMDB's link** when TMDB has one, with a "Take from TMDB" switch; switched off, you can type your own link or tick Unknown; the **Preview button stays** (it opens the trailer overlay). When TMDB has no trailer: an empty input with just the Unknown tick, no switch.
   - Rating (not on TMDB): an input, see decision U8 for the empty default.
   - **Remove every "Not on TMDB" / "Your choice" text.**
   - Cast: the row's label sits **above** the list; the list uses the full width in **two columns** with the role names allowed to wrap, **nothing is cut off**. TMDB's first 20 actors with their roles, fewer if TMDB lists fewer; the same ticking behaviour as today (nothing ticked by default; greyscale photos).
   - Seasons (series) keep their row; Composer keeps its choice when TMDB lists several.
4. **Preview** (new step, nothing to edit here): a larger card (poster with status pill and rating, title, type and year, genres) and a summary list of what will be saved: title, release date, runtime, rating, trailer, cast count. **The trailer shows a "Watch trailer" button (opens the overlay), or "Unknown" when there is none or it is unknown**; any other empty field shows "Unknown". The preview updates from the Check step. **Create** (the primary button) is here, "Back" returns to Check.
5. **Add by hand** (no TMDB): the same row style, the Movie/Series control, every field an input with the Unknown tick, "Cancel" and "Create"; no Preview step.
6. Keep: duplicate checks as warnings, never blocks; hidden mode behaviour; the trailer overlay stacking on top of the dialog; focus handling and Escape; `AddPage` stays the dialog content (architecture.md "Dialog content" rule).

## Tasks page

- **Remove the filter bar** (the per-field toggle and its counts) from the UI. The backend's `field` parameter and per-field counts stay in the API (do not touch the backend).
- Keep the summary ("3 entries need input"), the **Quick fill** button (primary, with a bolt icon), the task rows (poster, title on one line with tooltip, the missing fields as **dashed amber chips**, and "Refresh from TMDB" for entries that came from TMDB) and the paging.
- **Quick fill stays what it is today**: a wizard through the open tasks, **entry by entry** (not field by field): "Task n of m" with the amber progress track, the entry (poster, title, "Refresh from TMDB"), the entry form with **only its missing fields** (value input plus the Unknown tick), "Skip" and "Save", "Back to the inbox", and "No more tasks to fill in." at the end. Do not invent new controls (no star rating).
- The Tasks badge in the bar keeps counting down as before.

## Other pages

Restyle with the same tokens and components, **behaviour unchanged**: detail page, refresh (comparison) page (a "Yours / TMDB now" table with take switches in the new style; nothing ticked by default, nothing overwritten without ticking), trash, export, import, person page, login. Do not redesign their layouts beyond the tokens, spacing and controls above.

## Decide with me before building

Ask me these (with your suggestion) together with the design approval in step 1 below:
- **U6** dark only, or dark plus a light variant that follows the system setting (suggestion: dark only for now; a light variant doubles the contrast checks).
- **U7** "Watching" as a status choice when adding: today the stored status is only Watchlist or Watched, and "watching" is computed from a series' running watchthrough. Choosing Watching at creation would create the entry and then start a watchthrough (series only, start day today). Options: (a) series only, greyed out with a tooltip for movies (suggestion); (b) leave Watching off the add screen; (c) allow it for movies by changing how watching is tracked (not recommended). Check how the add flow and `WatchService` can do the create-then-start in one user action, and report the failure case (the entry is created but the watchthrough start fails).
- **U8** an empty rating defaults to Unknown (the tick starts ticked, unticks when I type a number, re-ticks when I clear the field), so the add flow no longer leaves a Rating task. Does this apply to rating only (suggestion) or to every field I type myself (tags, composer, a description TMDB lacks)? Note the consequence for the Tasks page: new entries from the add flow no longer get a Rating task; imports, older entries and newly added fields still do.
- Whether the quick-filter control should also scroll sideways at 375 px or wrap (suggestion: scroll sideways).

## Needs the backend

Probably nothing. Check these and tell me if any is missing: the poster path on the list entries (the list DTOs already carry `posterPath`; the frontend builds the TMDB image URL as the add flow does), the genre suggestions for the add input (`LabelService`), the start-watchthrough call for U7. If something is missing, add it with the backend rules (`SessionContext`, hidden-mode test with hidden data seeded, `HiddenModeLeakTest` entries).

## Hard rules from the project (do not break)

- **Normal and full build:** full-mode UI only in the designated `*.full.*` files; shared code never names the full mode; the build check (`frontend/scripts/check-build.mjs`) must stay green. Watch the marker words: no class, id, token or comment containing `hidden`, `adult`, `softcore`, `canHide`, `onlyHidden`, `visibility_off` in files of the normal build (CSS `overflow: hidden` and `aria-hidden` are allowed by the documented allowlist; prefer other names such as `collapsed`, `sr-only`). Material's own badge/overlay classes have tripped this before (`mat-badge-hidden`): check after every new Material component.
- **Components have inputs and outputs only and never import `services/`**; only pages (and the dialog content page) call services. Reuse existing components (`app-entry-card`, `app-tmdb-results`, `app-tmdb-preview`, `app-tmdb-diff`, `app-cast-picker`, `app-label-chips`, `app-value-or-unknown`, `app-trailer-input`, `app-similar-entries`, `app-more-menu`) and restyle or restructure them; do not copy them. A new reusable piece (the sliding segmented control, the poster thumbnail with the placeholder) is a component in `components/<name>/` with `.ts`, `.html`, `.scss` and `.spec.ts`.
- Hidden mode: nothing new may tell normal mode that something is hidden; the badge counts, progress, ratings and posters come from session-filtered responses. The `list-options` slot and `item-badge` keep their stand-in/`.full` pairs with the same API.
- Accessibility: every control keyboard-operable with a visible focus ring (the amber glow plus a 2 px outline for forced-colors), correct roles (radiogroup for the sliding controls, `role="switch"` for the TMDB switches, `role="status"` for the result count and warnings), labels that contain their visible text, no information by colour alone (status pills also carry text), tooltips on keyboard focus, `prefers-reduced-motion`, 375 px width usable (filters scroll sideways or wrap, dialogs full screen, the card grid reflows to 2 columns).
- Frontend by type, `HttpClient` only in `services/`, separate `.html` / `.scss` per page and component, specs written with each sub-task, both spec variants (`npm test -- --watch=false`) and both builds green.

## How to proceed

1. **Design first:** write it into `docs/plan.md` (a new Feature 9 with "Look", the library, add dialog and Tasks changes, replacing the outdated text of Feature 8 and Feature 4's add-flow description instead of appending; list the approved decisions U6 to U8), add the next free step number (18) to `docs/build-steps.md` (sub-tasks, model, effort: suggestion opus, high for the structure and the add dialog, sonnet for mechanical restyling sub-tasks; tests; done criteria) and to `docs/progress.md`, and update `docs/architecture.md` where components or pages move. Show me the design and the open decisions and **wait for my approval** before any code.
2. **Build** with one subagent per step, as `CLAUDE.md` describes. Suggested order, each sub-task leaving a working app: tokens and the Material theme (dark) → the sliding segmented control component, used for the quick filter first → list/card switch, the list and card rows with posters, tooltips and the removed "Needs input" badge → top bar, More menu and badge styling → add dialog shell and the Title, TMDB and error screens → the Check step (rows, switches, Unknown, genres, trailer, cast, warning dismissal) → the Preview step and moving Create there (and U7 if approved) → add by hand → Tasks page and Quick fill restyle (filter bar removed) → the other pages → phone layout, reduced motion and contrast pass → docs as built. Specs with each sub-task: the sliding control (click, arrows, URL sync), URL round trip with `view`, the title tooltip only when cut, no pill for Watched, the Check rows (switch off keeps the row's height, placeholder is TMDB's value, Unknown tick, genre dropdown closes on blur and Escape, trailer prefill), the warning staying dismissed, Preview showing "Watch trailer" or "Unknown", the cast list never truncated, the Tasks page without the filter bar, both variants and both builds. Move or delete specs of removed UI together with it.
3. **Manual check** on a throwaway run (`./mvnw spring-boot:test-run`, never the dev DB; port 8080 may be the user's `pmdb-app` container: use other ports, as in step 17) in the browser, desktop and 375 px, normal and full build: every page reachable, every former feature still works, the add flow end to end with the TMDB fixtures (with and without a duplicate, TMDB error, by hand), both library views, Quick fill.
4. **Review after implementing:** when the done criteria are verified, a full read-only review of the changed frontend (and any backend) code against `CLAUDE.md`, `docs/plan.md` and `docs/architecture.md`, including accessibility, contrast, motion and the full/normal build separation. Write the findings to `docs/review-<date>-restyle.md`, grouped into waves with model and effort, the same way as step 17. **Stop and ask me** which findings to apply, then apply the approved ones (one subagent per wave, commits `review R<n>: <what>`, every commit message ending with the exact `Co-Authored-By` line CLAUDE.md names), both suites green after each wave.
5. Archive the finished step (CLAUDE.md "Archive" rules).

**Done when:** the whole app uses the dark amber theme; the library has the sliding All · Watchlist · Watching · Watched filter and the list/card switch with posters, tooltips on cut titles, ratings placed as described and no "Needs input" badge; the add dialog has the four steps with the Check and Preview behaviour above; the Tasks page has no filter bar and the unchanged Quick fill wizard; all tests and the build check are green; the manual check passes; and the review's approved findings are applied.
