# Prompt: UI rework (one library page, slimmer navigation)

Paste everything below the line into a new session in this repo.

---

You are the coordinator for a frontend rework of the Personal Movie Database: **Library, Search, Continue watching and
Add merge into one library page, and the top bar shrinks to Library, Tasks, More and Logout**. Follow `CLAUDE.md`
exactly (coordinator loop, one subagent per step, working rules, commits). Read first: `CLAUDE.md`, `docs/plan.md`
(the sections on the list and quick filters, search and saved searches, continue watching, tasks, trash, export and
import, the add flow), `docs/architecture.md` (the frontend part, especially "Normal and full build"), and
`docs/progress.md`. Look at the current pages under `frontend/src/app/pages/` (`list`, `search`, `continue`, `add`,
`tasks`, `trash`, `export`, `import`) and at `app.html` / `app.ts` / `app.routes.ts` before designing.

This is mainly a frontend change. The backend changes only if the merged page needs something the API doesn't offer yet
(for example a title filter or watch progress on the list endpoint). Any such change follows all the backend rules,
including hidden mode.

## Goal

Browsing, searching and adding happen on one page. Rarely used pages move out of the top bar. No feature is lost.

## What I want

1. **Top bar:** `Library` · `Tasks` (with a badge showing the open task count; no badge at 0) · `More` · spacer ·
   `Logout`. "Continue watching", "Add", "Search", "Trash", "Export" and "Import" are no longer top-level links.
2. **More menu:** opens on hover **and** on click/tap, and works with the keyboard (Enter/Space opens it, arrow keys
   move, Escape closes it and returns focus). Items: Trash, Export, Import, each with an icon. Use Angular Material's
   menu (or the CDK) instead of building one by hand. Highlight More while one of its pages is active.
3. **Library page** (route `/`), top to bottom:
   - **Search row:** a title search input ("Search by title", filters as you type, debounced), an **Advanced** button
     and an **Add** button (`+`, the one primary button on the page).
   - **Advanced panel:** the Advanced button expands the existing query builder and saved searches (today's Search
     page) inline, below the search row. Results show in the same list as everything else. While conditions are
     active and the panel is collapsed, the button shows how many ("Advanced · 2"), and Clear resets them.
   - **Quick filters:** `All` · `Watchlist` · `Watched` · `Currently watching`. **Remove "Status needs input"**: Tasks
     covers it. Type filter, sort and list options stay next to them.
   - **List:** as today, plus: rows of entries being watched show the progress the Continue watching page shows today
     (for example "Watching · S1 E6 of 9"), and entries with open tasks get a small "needs input" badge.
   - Title search, quick filter, type, sort and advanced conditions all combine (AND). Decide with me how the quick
     filters and the title search map onto the query builder vs. the list endpoint (see below).
4. **Add:** the Add button opens the add flow (TMDB lookup, manual entry, duplicate warning, preview) without leaving
   the library, as a panel above the list or as a dialog: suggest one. The flow itself keeps working as today.
5. **Continue watching goes away** as a page: the "Currently watching" quick filter with the progress line replaces it.
   Check which sort order Continue watching uses today and keep it as the default sort for that filter.
6. **State in the URL:** title text, quick filter, type, sort, page and advanced conditions are kept in query params,
   so reload, back/forward and bookmarks work. **Old routes keep working:** `/search` opens the library with the
   Advanced panel open, `/continue` with "Currently watching", `/add` with the add flow open (redirects or thin
   wrappers, your choice).
7. **Tasks, Trash, Export, Import and the detail page** keep their behaviour. Only the way you get to them changes.
   Links pointing to the removed pages (for example the empty state "Start a series on its page", the Import page's
   "Open tasks", any `routerLink` to `/search`, `/continue` or `/add`) are updated.
8. **Hidden mode and the full build:** nothing new may tell normal mode that something is hidden. The task count badge
   uses the same `SessionContext`-respecting data as the Tasks page. Full-mode UI stays in the `*.full.*` files. If a
   merged component needs a full-mode variant, add one with the same API and keep `frontend/scripts/check-build.mjs`
   green.
9. **Phone width:** the search row, the quick filters (scrolling sideways or wrapping) and the More menu are usable on a
   375 px screen.

## Decide with me before building

Ask me these (with your suggestion) together with the design approval in step 1 below:
- whether Logout also moves into More, leaving Library, Tasks, More (suggestion: keep it in the bar, it's one word)
- Add as an inline panel or a dialog (suggestion: a dialog, since the preview and the duplicate warning need room)
- how the quick filters and title search combine with the query builder: as fixed extra conditions sent with the search
  request, or the list endpoint extended with the advanced conditions (suggestion: whichever needs no new backend query
  path; explain the trade-off)
- whether the library page should be renamed (for example "Movies and series" as the heading, "Library" in the bar)

## How to proceed

1. **Design first:** describe the new navigation and library page in `docs/plan.md` (replace the old text for the
   list, search and continue watching pages instead of appending), add a new step to `docs/build-steps.md` with the
   next free step number, sub-tasks, model and effort (suggestion: sonnet, high; it touches many pages), tests and done
   criteria, and add the step to `docs/progress.md`. Update `docs/architecture.md` if pages or components move. Show me
   the design and the open decisions and **wait for my approval** before any code.
2. **Build** with one subagent per step, as `CLAUDE.md` describes. Suggested order, each sub-task leaving a working app:
   shared library-state service and URL params → title search and quick filters on the list → progress line and
   needs-input badge → Advanced panel (move the query builder in, then delete the Search page) → Add flow from the
   library (then delete the Add page) → remove Continue watching → top bar, More menu and task badge → old-route
   redirects and link fixes → phone layout. Reuse the existing components (`app-query-group`, `app-saved-searches`,
   `app-list-options`, `app-entry-form`, `app-item-badge`) instead of copying them. Tests are written with each
   sub-task: specs for the combined filters, URL round trip, old-route redirects, the More menu (hover, click,
   keyboard), the task badge (hidden data seeded: the count must not include hidden entries in normal mode), both spec
   variants and both builds. Move or delete the specs of removed pages together with the pages.
3. **Manual check** on a throwaway run (`./mvnw spring-boot:test-run`, never the dev DB) in the browser, desktop and
   375 px width, normal and full build: every former page is reachable, and no feature is lost.
4. **Review after implementing:** when the step's done criteria are verified, run a full read-only review of the
   changed frontend (and any backend) code against `CLAUDE.md`, `docs/plan.md` and `docs/architecture.md`, including
   accessibility of the menu and the search row. Write the findings to `docs/review-<date>-ui-rework.md`, grouped into
   waves with model and effort, the same way as step 11. **Stop and ask me** which findings to apply, then apply the
   approved ones (one subagent per wave, commits `review R<n>: <what>`), with both test suites green after each wave.

**Done when:** the top bar shows only Library, Tasks (with badge), More and Logout; the library page does title
search, advanced search with saved searches, quick filters (without "Status needs input"), type, sort and adding; the
progress of currently watched series shows in the list; Trash, Export and Import are reachable through More with mouse,
touch and keyboard; old URLs still lead to the right view; all tests and the build check are green; the manual check
passes; and the review's approved findings are applied.
