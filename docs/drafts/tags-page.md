# Tags page: design draft

Status: **draft for the user's agreement.** Not yet in plan.md or build-steps.md (the genres design runs on another branch; this file keeps the two apart). Once agreed, the design moves into plan.md (a new feature after Feature 14) and a step into build-steps.md, and this draft is archived.

## 1. What exists today

- **`GET /api/tags?q&limit`** (`LabelController`): autocomplete. Normal mode sees tags that are visible and used by a visible entry (`VisibilitySpecs.tagVisibleTo`).
- **`PATCH /api/tags/{id}` `{hidden}`** (`FullAccessLabelController`, full only, unknown path in normal mode). `LabelService.update` with `TagRepository.merge`: hiding a visible tag that has a hidden twin of the same name (`lower(name)`, hidden) moves its entry links to the twin and **deletes the visible row**. So after a hide the row id can change or vanish: the page must reload its list after a toggle, not patch one row.
- **Full-mode hide UI today:** only studios and networks (`services/label-options.service.full.ts`, `kind: 'studio' | 'network'`). Tags have no UI.
- **Library filter:** the `tag` IN [name] condition. The entry page's chips already link there through `browseParams('tag', name)` in `pages/detail/detail.page.ts`.
- **The model to follow, the Actors page** (step 22, Feature 13): `GET /api/people/browse` (search, sort, `noPicture`, paging, a full-only `hidden` filter that normal mode ignores), counts from `PersonAggregates` (a Criteria fragment in the repository layer), a sealed view `PersonListItemView` with normal and full records, `components/person-options` (a `.full` slot that renders nothing in the normal build), `services/person-options.service.full.ts`.
- **Top bar:** `Library · Actors · Tasks · More · spacer · Logout`. At 375 px all four items stay (Feature 8). `More` is an `mat-menu` with Trash, Export, Import (`components/more-menu`).

## 2. Proposed design

### Page
- **Route** `/tags` (`pages/tags/tags.page.{ts,html,scss,spec.ts}`), heading "Tags", a count line like the Actors page ("12 tags"), a search field "Search by name" (same field as Actors).
- **Sort:** name A–Z (default) and "most used" (entries, then name). Both sort by the counts a session sees, so sorting never reveals a hidden entry.
- **Row:** the tag's name, linked to the library filtered by it (`browseParams('tag', name)`, the same link as the entry chips), and "N entries" (singular for 1). One line per tag in a dense list; no picture column.
- **Hidden marks (full only):** the existing `item-badge` slot shows an eye-off icon on a hidden tag (the data carries `hidden` only in full mode, so normal mode has no icon, no text, no switch). A "Hidden" switch on each row comes from a new slot `components/tag-options` (normal stand-in renders nothing; the full file holds the switch). After a change the page reloads the list (see the merge note above).
- **Zero-entry tags:** normal mode never lists a tag without a visible live entry. Full mode lists every tag, including unused ones with "0 entries" (open choice 3).
- **Paging:** none. One request, sorted, capped at 500 rows; the search narrows it (open choice 2).
- **Empty states:** normal mode with no visible tags: "No tags yet. Add them on an entry." Full mode the same text. No text that says anything is hidden.

### Top-bar link
- **Recommended: a "Tags" item in the More menu** (Trash, Export, Import, Tags). The bar keeps its four items at 375 px. The More menu is highlighted while the Tags route is active, like Trash / Export / Import.
- Alternative: a fifth top-bar item, which breaks the four-item rule at 375 px (the brand would have to shrink further).

### Entry page chips
- **Keep as they are:** the chips link to the library, with no hide switch (the user's decision). Hiding a tag happens only on the Tags page. Entry editing stays as it is: it changes the visible tags only, and hidden links stay untouched (plan.md, Feature 3).

### Backend
- **Endpoint:** `GET /api/tags/browse?q=&sort=name|entries` in `LabelController` (the GET path does not clash with `PATCH /api/tags/{id}`). Returns a plain list (no paging), capped at 500.
- **DTOs:** sealed `TagListItemView` permits `TagListItemResponse {id, name, entryCount}` (normal) and `FullTagListItemResponse {id, name, entryCount, hidden}` (full), the same shape as `PersonListItemView`. No `hidden` property reaches normal mode (separate records, not null values).
- **Counting rule:** `entryCount` = the number of **live** (not trashed) entries the session may see (`VisibilitySpecs.ownerVisibleTo`) that link to that tag row. Normal mode counts visible entries only; full mode counts all live entries, hidden ones included.
- **Repository:** a `TagAggregates` fragment, implemented with the Criteria API like `PersonAggregatesImpl` (a grouped count; Specifications can't group). Tag rows are filtered with `tagVisibleTo(ctx)`; the left join keeps unused tags for full mode. Normal mode gets only rows with a count above 0, because `tagVisibleTo` already requires a visible entry.
- **Service:** `LabelService.browseTags(ctx, q, sort)`. The controller maps with the mapper (`ctx` picks the record).
- **No `hidden` filter** in this draft (open choice 5). If wanted, it follows the Actors rule: a full-only parameter read as a plain string, ignored in normal mode.

### Frontend services and files
- **`services/tag.service.ts`** (new): `browse(q, sort)` for normal mode.
- **`services/tag-options.service.full.ts`** (new, full build only): `save(id, {hidden})` → `PATCH /api/tags/{id}`. A new file, not an extension of `label-options.service.full.ts`, so the genres branch (which will need the same for genres) doesn't conflict.
- **Library link:** move `browseParams` to a shared helper (`utils/`) if the Tags page and the detail page both need it, rather than copying it.

## 3. Hidden-mode tests (the leak checklist)

Seed one dataset with: a hidden tag; a visible tag used only by hidden entries; a visible tag used only by trashed entries; a visible tag with two visible and one hidden live entry.

- **`HiddenModeLeakTest` (GET endpoints are called automatically):** `/api/tags/browse` is covered with no required parameters, so no `SAMPLE_QUERY` entry is needed. Normal mode must not return the hidden tag, the two tags that only hidden or trashed entries use, or any `hidden` property.
- **Counts:** normal mode shows `entryCount` 2 for the mixed tag (full shows 3). Trashed entries count in neither mode.
- **Library consistency:** in normal mode, a visible tag's `entryCount` equals the total of `GET /api/entries` filtered with `tag IN [name]`. The test guards this, so a count can never reveal an entry the library hides.
- **Search:** `q` matching a hidden tag's name returns nothing, the same as an unknown name.
- **Sorting by count** in normal mode uses visible counts only (checked with the mixed tag and a hidden one with more entries).
- **Full mode:** a PATCH that hides a tag removes it from normal mode's list; a zero-entry tag is listed in full mode only.
- **PATCH** stays in `FULL_ONLY_ENDPOINTS` (normal mode: bare 404 for any method).
- **Build check:** `tag-options` and `tag-options.service.full.ts` are `.full` files, and the normal bundle must not contain them or the eye-off or "Hidden" texts of this page.

## 4. Open choices (the user to decide)

1. **Top-bar link:** a More-menu item (recommended) or a fifth top-bar item.
2. **Paging:** none, a 500-row cap with search (recommended), or paged like the Actors page.
3. **Zero-entry tags in full mode:** listed with "0 entries" (recommended), or left out. (Check first whether unused tags are deleted today; if they are, the question is moot.)
4. **Sort:** name A–Z and "most used" (recommended), or name only.
5. **Hidden-only filter in full mode:** left out (recommended), or added like the Actors page's full-only filter.
6. **Entry chips:** keep them as they are (recommended, per the user's decision).
7. **Full-mode count:** includes hidden entries (recommended; full mode sees all of them).
8. **Wording of the hide control:** "Hidden" switch with a line "Hide this tag on all entries", to match the actor wording still open in future-features.md.

## 5. Effort

- **Backend: M.** Aggregate fragment and its tests, two DTO records, the mapper branch, the endpoint, and the leak seeds.
- **Frontend: M.** Page, row, search and sort, More-menu item, full-only switch and its spec, and the library link.
- **Overall: M.** Smaller than the Actors page (no picture, no paging, no person page).

## 6. Merge notes (genres branch)

Both designs touch the same shared files, so whichever lands first makes the other rebase:
- `components/more-menu` (the Tags and Genres items),
- `controller/LabelController` and `FullAccessLabelController` (browse and PATCH per kind),
- `models/label.model.ts` and `services/label.service.ts`,
- `docs/plan.md`, `docs/build-steps.md` and `docs/future-features.md` (the items move on merge).

The draft's new files (`tag.service.ts`, `tag-options.service.full.ts`, `components/tag-options`) avoid the genres branch's likely new files.

## 7. After agreement (not done here)

- Move the design into plan.md (a Feature after 14), add a step to build-steps.md, and update the "Tags and genres pages" item in future-features.md (the tags half moves to archive when built).
- Update architecture.md "Hidden filtering" with the `TagAggregates` fragment.
