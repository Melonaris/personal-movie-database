# Built ideas from future-features.md (archive)

Sketches that became real features. The feature as built is in [plan.md](../plan.md); read these only for the history.

## 1. Actors list (cast) — built in step 13
**Moved to [plan.md](../plan.md) → Feature 5 (built in step 13, 2026-11-21), which replaces this sketch where they differ** (e.g. no "show more" yet, photos only as a preview in the picture input, decision D3). Kept here for the history.

Save selected actors and the characters they play with a movie or series.

- **Source:** TMDB credits, returned with the details request via `append_to_response=credits` (movies) or `aggregate_credits` (series: all seasons, with the number of episodes per actor). Each actor has a billing `order` (0 = first-billed).
- **Preview and refresh screen:** a "Cast" section with the first 20 actors by billing order: photo, name, character (e.g. "Al Pacino as Lt. Vincent Hanna"). The user ticks who to add. A "show more" button loads the rest of the cast.
- **Entry page:** the chosen actors with their character, each linking to a person page listing all the user's entries with that actor.
- **Data model:**
  - `person`: TMDB person id (unique), name, profile photo path, `hidden`. One row per person, shared by all entries.
  - `entry_cast`: entry, person, character, billing order, episode count (series).
- **Search:** conditions like "actor is …" in the step 6 search builder.
- **Hidden mode:** person lists, autocomplete and person pages only show people from visible entries. Persons can also be hidden themselves, like tags and genres.
- **Open decisions:**
  - which actors are pre-ticked (suggestion: none)
  - whether persons can be hidden (suggestion: yes, like tags)

## 2. Composer and other crew — the composer built in step 15
**Only the composer was built, as plan.md → Feature 6 (step 15, 2026-11-22), which replaces this sketch where they differ:** a composer table of its own (not `person`), one composer per entry, no hidden flag. Other crew (director, writers, director of photography) was not built. Kept here for the history.

Mention the composer (and possibly director, writers, director of photography) on an entry.

- **Source:** the same TMDB credits response as the cast. Crew members have a `department` and a `job`, e.g. "Original Music Composer", "Director", "Screenplay".
- **Preview and refresh screen:** a "Crew" section listing the key jobs found on TMDB, to tick like the cast.
- **Data model:** reuse `person` from feature 1, plus `entry_crew` (entry, person, job, department). Best built together with or after feature 1.
- **Search:** "composer is …", "director is …".
- **Hidden mode:** same rules as the cast.
- **Open decision:** which jobs to offer (suggestion: director, writers, composer, director of photography).

## 3. Trailer link — built in step 16
**Built as plan.md → Feature 7 (step 16, 2026-11-22), which replaces this sketch where they differ:** the key is stored; the trailer plays inside the app in an overlay (YouTube's no-cookie embed, the only origin the CSP lets the app frame) instead of a link to YouTube; only type "Trailer" counts (no teaser fallback); the language fallback is English, then videos without a language. Kept here for the history.

Show a link to the trailer on an entry.

- **Source:** TMDB `GET /movie/{id}/videos` and `GET /tv/{id}/videos` (or `append_to_response=videos`). Each video has a `site` (usually YouTube), a `key`, a `type` (Trailer, Teaser, Clip, …), a language and whether it's `official`.
- **Choice:** pick the official English trailer on YouTube if there is one, otherwise the first trailer, otherwise a teaser. Link as `https://www.youtube.com/watch?v=<key>`.
- **Storage:** either store the chosen video key on the entry (taken over through the preview and refresh screens like other TMDB values), or load it live when the entry page opens. *Suggestion: store it*, so it works offline and fits the "user chooses" rule.
- **Frontend:** a "Watch trailer" link that opens YouTube in a new tab. No embedded player, so no third-party content loads on its own.
- **No trailer:** many smaller or older titles have no videos on TMDB at all (checked: Heat has 17 videos, the small titles 615002 and 949983 have none). Some only have videos in other languages, only a teaser, or a YouTube video that was removed later. So the trailer is optional: no link shown when there is none (it's a `needs_input = false` field, so it never creates a task), a fallback to other languages, and the refresh screen can pick up a trailer added to TMDB later.
- **Open decision:** store the key or load live (suggestion: store).

## 4. Director — built in step 20
**Built as plan.md → Feature 11 (step 20, 2026-11-24), which replaces this sketch where they differ:** a list of directors per movie and a list of creators per series (TMDB `created_by`), one shared `filmmaker` table, at most the first two TMDB candidates pre-ticked. Kept here for the history.

One director per entry, taken from the same TMDB credits as the composer (crew member with job `Director`). Could follow Feature 6 (composer) almost 1:1: own table or a shared crew-person table, candidates on the TMDB preview, a difference on the comparison screen, filterable.
- **Open question, series:** TMDB rarely has one director for a show (it changes per episode); it has `created_by`. Store the creator for series, or leave the field empty?
- Widens the step 15 decision "only the composer, no other crew"; needs the user's agreement and a plan.md feature when picked.

## 5. Studio / network — built in step 21
**Built as plan.md → Feature 12 (step 21, 2026-11-24), which replaces this sketch where they differ:** two label kinds like genres, `studio` (movies and series) and `network` (series), lists with only TMDB's first pre-ticked, hideable in full mode, names on the detail page link to the library filter. Kept here for the history.

TMDB `production_companies` (movies and series) and `networks` (series only). A list per entry, more like genres than like the composer.
- **Noisy data:** TMDB lists every co-producer and financier; show only the first one or two, or let the user pick which to keep.
- For series, the network (HBO, Netflix, ...) is often the more useful value.
- Worth it mainly for browsing and filtering ("all A24 films"); hidden mode applies like for actors and genres.

## 6. Actors page (browse all actors) — built in step 22
**Built as plan.md → Feature 13 (step 22, 2026-11-25), which replaces this sketch where they differ:** sort by name and by entry count, pages like the library, lazy-loaded pictures, a No picture yet filter, the picture set through a context menu, and in the full build the marks and an Only hidden filter; actors without entries are not listed (not picked).

A `/people` page in the nav: browse and search all actors by name, each row linking to the existing person page (`/people/:id`, Feature 5 D1, which already lists the actor's entries and sets the picture). Today an actor can only be reached through one of their entries. Mostly frontend; `GET /api/people?q=&limit=` (D2) already searches actors the session can see. Best built after step 18 so it gets the new style from the start.
- **Sorting:** by name only, or also by number of entries ("who do I watch most")? The count is a new aggregate: in normal mode it counts only visible, live entries and hidden actors are never listed (Criteria query with `VisibilitySpecs`; leak test with hidden data seeded).
- **Paging:** casts add up to hundreds of actors; the current endpoint has a `limit` but no paging (pages or infinite scroll).
- **Pictures in the list:** each picture loads from its URL's host, so a list page means many outside requests. Options: lazy-load, show on request like the actor suggestions (R55b), or only for actors with a picture.
- **Actors without entries** (after a permanent delete) don't exist in normal mode; full mode could list them for tidying up (extra scope, `.full` files only).
- **Maybe:** set the picture from the list; a "no picture yet" filter to work through the gaps.

## 7. Actor pictures, part 1 (TMDB photo choice when browsing actors) — built
**Built (plan.md → Feature 13 and Feature 5 D3, 2026-11-26):** the Actors page's picture dialog (`picture-dialog`, using `picture-editor`) offers TMDB's photo (greyscale preview) or your own URL, like the entry page's cast and the person page. Since 2026-11-26 TMDB profile photos are also stored and previewed for cast members TMDB flags adult.

The idea was: the TMDB picture suggestion is also offered when browsing actors (the Actors page and the actor's own page), not only in the add flow.

## 8. Quick actions from the library (context menu) — built in step 24
**Built as plan.md → Feature 15 (step 24, 2026-11-26), which replaces this sketch where they differ:** right-click, long-press and a ⋮ button on rows (cards: right-click and long-press only) open a menu per state: Mark as watched / Add a viewing (movies), Mark as watched (series on the watchlist), Mark as watched / Next episode / Next season / Update progress (series being watched), Start watching (watched series); every action reloads the library and shows a message with Undo.

The original sketch:
- A series that is being watched gets **Update progress**: a small dialog with the season and episode inputs (the same check as the detail page progress, so an episode must exist) and two shortcut buttons: **Next episode** (one episode on) and **First episode of next season**.
- A movie gets **Mark as watched**, a quick button that logs a viewing for today (a watch event, the same as the detail page "Log a viewing" without the note).
- A series gets **Finished watching**, a quick button that finishes the series watchthrough (status Watched, the watchthrough marked finished). It does not log a movie-style viewing.
- The menu is a context menu on the library rows and cards (a long press on touch, where there is no right-click).

## 9. Actor pictures, part 2 (actor picture tasks) — built in step 25
**Built as plan.md → Feature 19 (step 27, built as "step 25", 2026-11-26), which replaces this sketch where they differ:** an actor with a live role, no picture and no "left empty" mark is a task in its own section on the Tasks page (one row per actor, collapsible, below the entry inbox): Assign a picture (the Actors page's picture dialog) or Leave empty (the unknown mark `person.picture_unknown`, V12, with Undo); the Tasks badge counts both kinds; the mark shows on the Actors page and can be cleared there; export file version 8.

The original sketch: an actor without a picture creates a task, like any empty field: "assign a picture" or "leave empty" (which is the unknown mark); proposed as its own section on the Tasks page, one row per actor, because the picture is shared by all the actor's entries.

## 10. Tags page — built (not yet in plan.md)
**Built as a page of its own, next to the Genres page:** lists the tags with how many live entries use each, search by name and sort, a link to the library filtered by the tag; in full mode a card menu sets Hide tag and Delete tag (with a confirmation giving the entry count; `DELETE /api/tags/{id}` is `@FullAccessOnly`). Normal mode sees only visible tags that visible entries use. Recorded in progress.md (branch feature/delete-tag-context-action, 2026-11-27); plan.md has no section for it yet, so write one (Feature 16 covers only the Genres page).

The original sketch: the "Tags and genres pages" idea from the 2026-11-26 decision (hiding belongs to the object's own view), of which the Genres page (item 9's Feature 16) was the first half.

## 11. Breadcrumbs on subpages — built (entry, actor and collection pages)
**Built as one shared breadcrumb component, described in plan.md → Feature 20 (the collection trail in navigation state) and the entry and actor pages in their features.** The rules of the sketch: `Library › Title` on an entry, `Actors › Name` on an actor, no crumb on genre, tag and studio pages, and on a collection the trail `Collections › Parent › Sub` kept in navigation state, reset by any other way of opening a collection.

## 12. Create Collections — built in step 28
**Built as plan.md → Feature 20 (step 28):** collections that hold sub-collections and entries, with hidden and normal collections kept apart. The sketch's question (a separate page or a mode of the library) was answered by the Collections page.

## 13. Hiding labels and modal scope — checked and fixed (no plan change)
The "where is hiding set" and "which page or modal offers which actions" checks were resolved in the code: hiding is set where each object's own view offers it, and each page and modal only offers actions for its own concern.

## 14. Trailers from Dailymotion — built in step 29
**Built as plan.md → Feature 7 and Feature 21 (step 29):** a trailer can be a Dailymotion video, entered as a Dailymotion link and played in the same overlay; stored as `dailymotion:<id>` next to the bare YouTube key (migration V15). Other sites are still open (future-features.md). The original item, as written before the step:

- **L, Trailers from other sites (e.g. Dailymotion):** trailers are YouTube-only today: the database accepts only the 11-character YouTube key, TMDB's trailers are picked only when the site is YouTube, and the entry form asks for a YouTube link. Supporting other sites means storing the site with the key (a column and its check), picking TMDB's trailers for every supported site, accepting the matching links in the form, and embedding each site's player on the trailer dialog. **Dailymotion is planned as step 29** (plan.md Feature 21: one site-tagged value instead of a second column; TMDB stays YouTube-only).

## 14. Multi-Character Actor Display — built in step 31
**Built as plan.md → Feature 23 (step 31):** the entry page's Cast tab shows an actor with several roles once (layout B, stacked lines), each role with its own edit and remove. Original line: "Display actors that portray multiple characters in a movie more cleanly."
