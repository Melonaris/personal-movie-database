# Future features

Ideas for later. **Not planned yet and not to be built unless the user asks.** When one is picked, turn it into a step in [build-steps.md](build-steps.md) and add its design to [plan.md](plan.md).

All of them follow the usual rules: [architecture.md](architecture.md), hidden mode (nothing reachable only through a hidden entry may show up in normal mode), and the TMDB rule that TMDB never writes to an entry without the user choosing it.

---

Built so far: 1. Actors list (cast), now plan.md Feature 5; 2. the composer (only the composer of feature 2's crew), now plan.md Feature 6; 3. the trailer, now plan.md Feature 7; 4. director and creator, now plan.md Feature 11; 5. studio and network, now plan.md Feature 12; 6. the Actors page, now plan.md Feature 13 (sketches in [archive/future-features-built.md](archive/future-features-built.md)).

---

## To do

Grouped by kind, smallest effort first within each group. Effort is a rough guess: **S** = frontend only, one place, a few specs; **M** = frontend and a small backend or data change, or a new page; **L** = a data model or design change, or several parts that must stay consistent.

### UI fixes
- **S, Where hiding is set today (check the labels):** movies and series in the full build's entry form (edit and add flow); actors on the actor's own page (full build; the cast row shows the same options, see "Actor hide wording"); studios and networks next to the chip on the detail page (full build); tags and genres API only; composers and directors or creators have no hidden flag.
- **M, Position an actor's picture in the circle:** a control to drag or zoom an actor's picture inside the round frame (the cast rows, the Actors page and the picture dialog), so the face sits where you want it. The picture is one per actor (shared by all their roles), so the position can be stored on the actor's row as a few numbers (for example horizontal and vertical offset and zoom), not in a new table. A new table would only be needed if an actor could have several pictures. The position is shared like the picture is, so the same hidden-mode note applies (plan.md, Feature 3, residual risk 7).

### Feature expansion
- **S to M, Hiding tags and genres:** the backend accepts `PATCH /api/tags/{id}` and `/api/genres/{id}` with `{hidden}` in full sessions, but the detail page only shows the hide switch for studios and networks (`labelGroups`, `browse`). Add the switch for tags and genres (full build only), or decide they stay API-only. The Tags page would use the same action.
- **M, Change the watch status on the entry page:** the status (Watchlist · Watching · Watched) can be changed right on an entry's page, without opening the edit form: from Watchlist to Watched, or to Watching (series only), or back to Watchlist. The add flow already has this control (a sliding Watchlist · Watching · Watched switch, Watching only for a series); the entry page would reuse it. Setting Watched or Watching must follow the existing rules: a movie logs a viewing, a series starts or finishes a watchthrough (see the quick actions item), so the control and those actions stay consistent.
- **M, Actor pictures, part 1:** the TMDB picture suggestion is also offered when browsing actors (the Actors page and the actor's own page), not only in the add flow.
- **M to L, Quick actions from the library (context menu):** a right-click on a library item opens a menu.
  - A series that is being watched gets **Update progress**: a small dialog with the season and episode inputs (the same check as the detail page's progress, so an episode must exist) and two shortcut buttons: **Next episode** (one episode on) and **First episode of next season**.
  - A movie gets **Mark as watched**, a quick button that logs a viewing for today (a watch event, the same as the detail page's "Log a viewing" without the note).
  - A series gets **Finished watching**, a quick button that finishes the series' watchthrough (status Watched, the watchthrough marked finished). It does not log a movie-style viewing: a series has no watch log, only watchthroughs.
  - The progress change reuses the watchthrough's existing progress rule (`setProgress` on the detail page). The menu is a context menu on the library rows and cards (a long press on touch, where there is no right-click).
- **L, Actor pictures, part 2:** an actor without a picture creates a task, like any empty field: "assign a picture" or "leave empty" (which is the unknown mark). Open question: tasks are listed per entry, and an actor is not an entry, so the task would have to show on each movie that actor is in, or on the Actors page. Decide which; it changes how tasks work.
- **L, Trailers from other sites (e.g. Dailymotion):** trailers are YouTube-only today: the database accepts only the 11-character YouTube key, TMDB's trailers are picked only when the site is YouTube, and the entry form asks for a YouTube link. Supporting other sites means storing the site with the key (a column and its check), picking TMDB's trailers for every supported site, accepting the matching links in the form, and embedding each site's player on the trailer dialog.

### New feature
- **M, Tags page (new subpage):** lists the existing tags so they can be browsed (by name, with how many entries use each one, and a link to the library filtered by the tag). In full mode it also sets a tag hidden or visible. Normal mode sees only the visible tags that visible entries use (a new endpoint with counts, so it needs the hidden-mode leak tests). Decide whether genres get the same page.

### Changed, not committed (needs your check on screen)
- **Poster on the entry page:** the poster is shown as the image above the facts in the left column (200 × 300, 140 × 210 on a phone), the title's placeholder when there is none; the "Poster" text row is gone.
- **Tag and genre chips open the library:** a tag or genre on an entry's page links to the library filtered by it (`tag` / `genre` IN [name], shown as an Advanced condition).
- **Demo top bar on phones:** on a phone the demo's badge and menu take their own thin row below the bar (the bar may wrap); the page no longer gets wider than the phone. The real build's bar is unchanged.
- **Movie (detail) page layout:** from 900 px two columns, the facts on the left (2 parts), the cast, watch log or watchthrough and options on the right (3 parts); actions and errors span both; stacked on a phone. Cast rows are compact (Edit and Remove at the right on desktop, under the name on a phone).
- **Library toolbar and Advanced panel:** the AND / OR toggle sits on the left border of its group and appears from two conditions up, with a sliding pill; the condition dropdowns are Material selects; quick filters and Type are hidden while the panel is open (sort and view switch stay); Type defaults to "All" with its label in the border; Type, Sort and the hidden toggle sit in the toolbar, with Type and Sort about 40 px high; on a phone Type takes a line of its own.
- **Entry screen buttons:** Edit sits in line with the title, followed by an ellipsis button whose menu holds Refresh from TMDB and Move to trash; while editing, Save and Cancel sit above the fields. The Trailer button sits right under the poster, centred on it.
- **Title and search fields:** no box shadow around the field, so the outline is the only frame and the floating label sits in its gap.
- **Add flow:** saving a new entry closes the dialog and the library stays, reloaded with the new entry (only a series whose watchthrough did not start still opens its page).

### Decisions needed
- **Actor hide wording:** say "Hide this actor in all movies" on the actor's control, and keep the movie's cast row to "Remove from this movie". Confirm.
- **Keyboard on the Movie / Series control in the Add dialog:** Tab lands on the selected option, and the arrow keys switch. Pick one: (1) arrows switch, Enter confirms the step; (2) Enter switches to the focused option; (3) something else.
- **Toolbar and advanced panel:** confirm the AND / OR side, the hidden quick filters and Type while the panel is open, and Type on its own line on a phone. Say if any of this should differ.
- **Detail page split:** confirm the two-column split (2 : 3) and the widths.
