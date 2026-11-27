# Genres page: draft design

Status: **draft, not approved.** Written on branch `claude/genres-page-design-9c0418` to be agreed first. It is not in plan.md or build-steps.md yet (that happens once the user agrees; this file is then archived or folded in). Source: future-features.md, "Tags and genres pages" (New feature, the user's decision of 2026-11-26). Effort: **M** (see the end).

## 1. What the page is

A page of the genres, one row each, that lists:
- the genre's name,
- how many entries use it (`12 entries`, `1 entry`),
- a link on the name to the library filtered by it (`genre` IN [name], the same as the entry page's genre chips and the advanced panel),
- in the full build only: a "Hidden" switch per row (saves `PATCH /api/genres/{id}` `{hidden}`), and the eye-off mark on a hidden row.

Hiding stays on the page that shows the genre (the user's 2026-11-26 decision): no hide switch on the entry page's genre chips, which stay as they are today.

## 2. Which genres are listed

**Proposal: only genres that at least one live entry the session can see uses** (no list of all TMDB genres).

- Genres are rows created when an entry is saved with them (TMDB import or a typed name). TMDB has a fixed list (about 19 movie and 16 TV genres), but the app only stores the ones it has used, and the app does not read TMDB's full genre list anywhere (`GET /genre/*/list` is not called today). Showing "all known genres" would need either a new TMDB call (cached) or a hard-coded list, and would show genres nobody uses. Neither is worth it.
- **Normal mode:** a genre the session sees (not hidden) and used by at least one visible entry (not hidden, not trashed). This is the same rule as genre suggestions and search (`genreVisibleTo`, residual risk 6 and Feature 3). A genre only hidden or trashed entries use is absent.
- **Full mode:** every genre used by at least one **live** entry (hidden entries included, trashed ones not). A hidden genre that is only used by trashed entries is absent, so it cannot be un-hidden on this page (open choice 6, below).

## 3. Backend

One new GET endpoint, plus the existing PATCH (already there):

`GET /api/genres/browse?q=&sort=name|entries` → a list (no paging, see choice 3):

```
[{ "genre": {"id", "name"}, "entryCount": 12 }]
```

Full mode: the `genre` object also has `hidden` (a full DTO `FullGenreRow`, like `FullPersonResponse`). Normal responses have no `hidden` property (separate DTO, not a null).

- `q`: the name contains the text, ignoring case (trimmed; blank = no filter). Same rule as `GET /api/genres?q=`.
- `sort`: `name` (A–Z ignoring case, then id; default) or `entries` (count descending, then name, then id). Unknown value → 400 `sort`, like the people browse.
- `entryCount` counts **distinct** entries (an entry carries a genre once, but the join must still count distinct).
- Where: `LabelController` (thin) → `LabelService.genreUsage(ctx, query)` → a repository fragment `GenreAggregates` / `GenreAggregatesImpl`, like `PersonAggregates` (step 22): one Criteria query `entry_genre` join `genre` join `entry`, grouped by genre, with the visibility of `VisibilitySpecs` (`entryVisibleTo` for the entry side, `genreVisibleTo` for normal mode's genre side). No native SQL, no JPQL outside `repository/`, no `boolean fullAccess` parameter (the ctx is passed).
- The genre side and the entry side are the same query in both modes: normal mode just adds the `hidden = false` filters; a genre with no visible entry falls out through `HAVING count > 0` / the inner join, so the "used by a visible entry" rule needs no second query.

**Path check (to verify when built):** `/api/genres/browse` is a literal GET sibling of the full-only `PATCH /api/genres/{id}`. In normal mode a `PATCH /api/genres/browse` could answer 405 (the literal path exists, the method doesn't), while `PATCH /api/genres/<uuid>` answers the bare 404. That would show that `browse` is a path, not that hiding exists, but it breaks the "answers like an unknown path" rule. Build step: add `HiddenModeLeakTest` cases for PATCH and other methods on `/api/genres/browse`, and check how `FullAccessHandlerMapping` answers; the same question exists for `/api/people/browse` (step 22) and should be checked there too.

## 4. Hidden mode

- Normal mode never lists a hidden genre, or a genre only hidden or trashed entries use. Its counts count visible live entries only. No count includes a hidden or trashed entry, and nothing says a row was left out.
- `HiddenModeLeakTest` discovers the GET (no required parameters, `SAMPLE_QUERY` adds `sort=entries` and a `q` that matches the seed's hidden genre). The seed needs: a hidden genre; a genre only on a hidden entry; a genre only on a trashed entry; a visible genre on one visible and one hidden entry (normal count 1, full count 2). Normal responses have no `hidden` property.
- Full mode: the `hidden` flag and the counts include hidden entries. Counts in full mode are one total (no split "12 · 3 hidden", same as the Actors page decision).
- No new residual risk is expected: the page shows only names and counts that normal mode already gets from visible entries, and the counts only come from visible entries.
- Leak checklist additions (plan.md Feature 3): `/api/genres/browse` in the list of GET endpoints the leak test covers; the full-only PATCH is already in `FULL_ONLY_ENDPOINTS` and `WRITE_ENDPOINT_TESTS`, so nothing new there.

## 5. Frontend

- Route `/genres` (`pages/genres/`, lazy-loaded, `authGuard`), tab title "Genres". Same shape as the Actors page's header and search, but with no paginator and no context menu.
- Page, top to bottom: heading "Genres" with the count ("23 genres"; full mode the same total); one search field "Search by name" (filters as you type, debounced 300 ms, clear button); sort as the existing `segmented-control` (**Name** · **Most entries**); the rows.
- **Rows** (a list, one per genre): the name (a link to `/?adv=` with `genre` IN [name], as the detail page's chips do), the count right-aligned ("12 entries", the number in amber like the Actors rows), and in the full build a `label-options` switch ("Hidden: <name>") plus the eye-off mark from `item-badge`. No picture, no ⋮ menu (nothing to set on a genre).
- **Empty states:** no genres at all → "No genres yet. They appear when an entry gets one from TMDB or by hand."; a search without matches → `No genre matches "<text>".`
- **URL state** (like `utils/library-query.ts`): `/genres?q=&sort=entries`; defaults are not written.
- **Full build:** the switch is the existing `components/label-options` slot (already a `.full` component with a "Hidden: <name>" switch), so the page reuses it and shared code never names `hidden`. Its service `services/label-options.service.full.ts` only takes `'studio' | 'network'` today: it needs `'genre'` added (path `/api/genres`). A small change to a shared-looking API, not a new slot. The normal build's stand-in renders nothing.
- After a hide or show: the row stays in place and the switch shows what is saved (as the studio chip does). The count does not change, because hiding only changes the label, never the entries. The page does not reload.

## 6. Top bar

Current top bar (`app.html`): `Library · Actors · Tasks · More · Logout`; More holds Trash, Export, Import.

**Proposal: put Genres in the More menu** (a `mat-menu-item` routerLink, like Trash/Export/Import), not as its own top-bar link. Reasons: the bar already has five items and Feature 13 only just made it fit at 375 px; the tags page (another branch, same shape) would be a second new link; More is the place for pages that are not used every day. The More menu's items can be shared with the tags page by a one-line change at merge time.

Alternative: its own `Genres` link next to Actors. It fits at 375 px only if the link padding tightens (Feature 13 allowed that), and it would make the bar six items once Tags is in.

## 7. The entry page's genre chips

**Stay as they are**: the chips link to the library filtered by the genre, as built (future-features, "Tag and genre chips open the library"). No hide switch on the chips (the 2026-11-26 decision). The Genres page is the only place to hide a genre, like the Actors page for actors.

## 8. Studios and networks, and the two hiding models

Today studios and networks have a "Hidden" switch next to each chip on the detail page (full build, R113, approved 2026-11-24). Genres do not, and the 2026-11-26 decision says genres and tags hide on their own page. So the two models differ:

- **Chip model** (studios, networks today): the switch is on the entry page, beside each chip. Works because the labels are few per entry and the chip is the only place they appear. Its cost: the same hide control appears on every entry page that uses the label, and the user must visit an entry to hide a label they never see there.
- **Own-page model** (actors today, Actors page; genres and tags by the 2026-11-26 decision): the object is listed on its own page with counts, and hiding happens there. This is the model in this draft, and it matches the future-features item the user approved. I recommend it for genres (a genre is a browse category, like an actor, and a list of them is only useful with counts).

Open for the user: whether studios and networks should move to their own pages later (not part of this step; noted here so the choice is visible). Nothing here changes the studio chip switch.

## 9. Open choices (for the user to agree)

1. **Which genres:** used by a live entry the session sees (recommended, above) vs. all known TMDB genres (needs a TMDB list call or a hard-coded list and shows unused ones).
2. **Top bar:** More menu (recommended) vs. its own link next to Actors.
3. **Paging:** none (recommended; a genre list is short: about 35 TMDB genres at most plus typed ones) vs. pages like the Actors page (25 / 50 / 100). With no paging, the endpoint returns the whole list; a cap (for example 500 rows) guards against unusual data.
4. **Sort and search:** Name (default) and Most entries, plus the search field (recommended, the same as the Actors page's two sorts) vs. name only.
5. **Full-mode counts:** one total including hidden entries (recommended, like the Actors page) vs. a split count or a "has hidden entries" mark (not picked for actors either).
6. **Full mode, genres used only by trashed entries:** left out (recommended; matches "live entries only" everywhere) vs. shown (a hidden genre then stays reachable on the page, but a trashed-only visible genre would show a count of 0 or need a rule).
7. **Hiding model:** own-page switch for genres (recommended, the 2026-11-26 decision) vs. the chip switch on the entry page like studios (rejected by that decision; asking again only if the user wants the two kinds to match).
8. **Demo build:** the demo seed already has genres, so the page works in the demo without a seed change (the demo seed gets a hidden genre only if the page needs one to show; recommended: no change to the seed for this step).

## 10. Effort

**M.** Backend: one GET endpoint, one aggregate fragment, a DTO pair (normal and full), mapper, leak-test cases (seed rows, GET, PATCH path check). Frontend: one new page with a search, a sort and a list, a route, a More-menu item, the `label-options` service's `'genre'` kind, page specs, and the build check's markers. No data-model change (no migration, the tables exist), no export change.

Could be **S** only if the page shows no hide switch (read-only list): not what the user asked for.

## 11. Not in this step

Hiding tags (the tags page, another branch: this page must not change the tags API); studios and networks getting their own pages; sorting by something other than name and count; a genre's own page (a list of its entries is the library filter); bulk hiding; changing genre names or merging genres.

## As built

Built on branch `claude/genres-page-design-9c0418` with the decisions of the discussion (which override the open choices above: genres used by a live visible entry; the More menu; no paging; name and entries sorts; one count including hidden entries in full mode; full-mode hiding through the existing `PATCH /api/genres/{id}`). Closest readings and deviations:

- **Endpoint:** `GET /api/genres/browse?q=&sort=name|entries` (`LabelController`) → `LabelService.browseGenres` → `GenreRepository` fragment `GenreAggregates` / `GenreAggregatesImpl` (Criteria: entries joined to `genres`, grouped by genre, `countDistinct` of the entry; `ownerVisibleTo` on the entry, `linkedLabelVisibleTo` on the genre; `LabelSpecs.nameContains(cb, from, q)` is the join-based name filter). An unknown sort is 400 `sort`.
- **Rows:** `GenreUsageResponse {genre: LabelView, entryCount}`. The genre is the existing `LabelResponse` (normal) or `FullLabelResponse` (full, with `hidden`), so no separate full DTO was needed; a normal row has no `hidden` property.
- **Method handling (deviation from the default):** the path has no method condition. GET and HEAD are served; any other method throws `NoResourceFoundException`, so a wrong method answers the bare 404 of an unknown path (not the 405 with `Allow: GET` that a GET-only mapping gives). `HiddenModeLeakTest` compares PATCH, POST, PUT and DELETE on the path with `PATCH /api/genres/<random uuid>` in normal mode. The leak test's GET discovery treats a mapping without a method condition as a GET candidate.
- **Not changed:** `/api/people/browse` (step 22) is still GET-only and answers 405 to other methods in normal mode. That reveals only that a public GET path exists; it was left as it is and can get the same treatment if wanted.
- **Seed (leak test):** a hidden genre (existing), a genre only hidden entries carry, a genre only a visible trashed entry carries ("Trash-only genre", not secret, since the trash lists visible labels), and Drama on the hidden movie as well as the visible one (normal count 1, full count 2).
- **Frontend:** route `/genres` (`pages/genres/`, lazy, `authGuard`, title "Genres"); the More menu item "Genres" (icon `category`, added to the Material Symbols list in `index.html`); the page has the heading "Genres", the search field (debounced 300 ms), and one row below it with the sort toggle (`segmented-control`, which slides) on the left and the count ("23 genres" / "1 genre", polite live region) on the right. Empty texts: `No genre matches "<text>".` and `No genres yet.`. URL state `?q=&sort=entries`.
- **Cards:** `components/genre-card` (shared): one link covering the card to the library filtered by the genre (`genreLibraryParams`, the entry page's chip link), the name on one line with ellipsis, the count under it. The menu exists only where `genreMenuOptions` returns items (full build): a ⋮ button above the link, right-click (native menu kept in the normal build), the menu key and Shift+F10. Long-press is not offered for genres.
- **Full build only:** `components/genre-mark` (stand-in renders nothing; full: a shaded card with the eye-off mark and "Hidden") and `utils/genre-options` (stand-in: no items, unchanged item; full: "Hide genre" / "Show genre" with `{hidden}`, and `withGenreChange` applies the saved change to the card in place, no reload). Saving goes through `LabelOptionsService.save('genre', id, change)`, which the full file sends to `PATCH /api/genres/{id}`. `angular.json`: both full build configurations replace the two files.
- **Titles:** the heading is "Genres" alone; the count sits in the sort row (the draft's "beside the sort toggle" placement), not beside the heading.
- **Tests:** `GenreBrowseTest` (normal and full rows, distinct counts, sorts, the name filter with trimming, the 400); `HiddenModeLeakTest` (`SAMPLE_QUERY` for the endpoint, the discovery, `theGenresPageListsAndCountsOnlyWhatNormalModeCanSee`); frontend specs for the page, the card, the mark, the service, the query helpers, the label-options service and the More menu.

### Later changes from the user's review (2026-11-27)
- **Hidden card overflow:** the full build's shade took `border-radius: inherit` from the mark's host (no radius), so its square corners showed past the card's rounded border. The card's link now has the card radius minus its 1px border and `overflow: hidden`, which clips the shade; card and link are `box-sizing: border-box` so they fit their grid cell.
- **Only hidden everywhere as a toggle button** (the user's decision): wherever a search has an Only hidden filter, it is the `.pmdb-chip` toggle button with `aria-pressed` and the eye icon (Actors page, Genres page, and now the library's `list-options`, which was an `app-toggle-switch` since review R99). The hide switches on single objects (`person-options`, `label-options`, `entry-options`) are unchanged. plan.md (Feature 3 / R99 wording) needs this when the draft is folded in.
- **Top bar** (the user's decision, replacing open choice 2): Genres is a top-bar link between Actors and Tasks (`Library · Actors · Genres · Tasks · More · Logout`), no longer in the More menu. On a phone the bar wraps what does not fit (the existing rule), so the page never gets wider.
