# Tags page: draft

Status: **built on branch `claude/tags-page`, not yet in plan.md or build-steps.md.** The Tags page mirrors the Genres page ([genres-page.md](genres-page.md), "As built" and "Later changes"); the older row-list design of this draft was dropped in favour of it. Source: future-features.md, "Tags and genres pages". When the user agrees, the design folds into plan.md and this file is archived.

## What exists besides the page

- `GET /api/tags?q&limit` (autocomplete) and the full-only `PATCH /api/tags/{id}` `{hidden}` (`FullAccessLabelController`). Hiding or showing a tag can **merge** it into a same-named twin (`TagRepository.merge` relinks the entries and deletes the source row), so the row's id can change or vanish.
- The entry page's tag chips link to the library (`tag IN [name]`) and have no hide switch; hiding a tag happens only on the Tags page.

## As built

- **Endpoint:** `GET /api/tags/browse?q=&sort=name|entries` (`LabelController`) -> `LabelService.browseTags` -> `TagRepository` fragment `TagAggregates` / `TagAggregatesImpl` (Criteria, `countDistinct` entries, `ownerVisibleTo` on the entry, `linkedLabelVisibleTo` on the tag, `LabelSpecs.nameContains`). Same rules as genres: only tags a live entry the session sees carries; normal mode never lists a hidden tag or one only hidden or trashed entries carry; full mode counts hidden entries too; no paging; unknown sort is 400 `sort`.
- **Rows:** `TagUsageResponse {tag: LabelView, entryCount}`; normal rows have no `hidden`.
- **Method handling:** like `/api/genres/browse`: GET and HEAD are served, any other method answers the bare 404 of `PATCH /api/tags/<id>`.
- **Frontend:** route `/tags` (lazy, `authGuard`, title "Tags"); top-bar link `Library · Actors · Genres · Tags · Tasks · More · Logout`; `models/tag.model.ts`, `TagService`, `utils/tags-query` (URL state `?q=&sort=entries`, `tagLibraryParams` = the entry chip's link), `components/tag-card` (same card and grid cell as the genre card, count right-aligned), `tag-mark`, `tag-list-options` (full: Only hidden toggle) with `.full` variants, `utils/tag-options` (+ `.full`: "Hide tag" / "Show tag"), `utils/tag-list-options` (+ `.full`). `LabelOptionsService` has a `'tag'` kind (`PATCH /api/tags/{id}`, full file only). `angular.json`: both full configurations replace the tag files.
- **Deviation from genres:** after a hide or show the page **reloads the list** instead of patching the card in place (the merge note above); the focus returns to the card if it is still listed, else to the search field. The genre files were mirrored, not shared (the card, mark and option helpers are typed to the genre model).
- **Seed (leak test):** the hidden tag (existing), a tag only hidden entries carry, a tag only a visible trashed entry carries ("Trash-only tag"), and `crime` on the visible and a hidden entry (normal count 1, full 2).
- **Tests:** `TagBrowseTest`, `HiddenModeLeakTest` (`SAMPLE_QUERY`, discovery, `theTagsPageListsAndCountsOnlyWhatNormalModeCanSee`, PATCH stays full-only), specs for the page, card, mark, list options, service, query helpers and label-options service.
