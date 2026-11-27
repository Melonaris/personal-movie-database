# Future features

Ideas for later. **Not planned yet and not to be built unless the user asks.** When one is picked, turn it into a step in [build-steps.md](build-steps.md) and add its design to [plan.md](plan.md).

All of them follow the usual rules: [architecture.md](architecture.md), hidden mode (nothing reachable only through a hidden entry may show up in normal mode), and the TMDB rule that TMDB never writes to an entry without the user choosing it.

---

**Status (checked against the code on 2026-11-26):** 9 ideas are built, 6 are still to do (listed under To do below). Built: 1. Actors list (cast), now plan.md Feature 5; 2. the composer (only the composer of feature 2's crew), now plan.md Feature 6; 3. the trailer, now plan.md Feature 7; 4. director and creator, now plan.md Feature 11; 5. studio and network, now plan.md Feature 12; 6. the Actors page, now plan.md Feature 13; 7. actor pictures, part 1 (the TMDB photo choice on the Actors page, plan.md Feature 13 and D3); 8. quick actions from the library (context menu), now plan.md Feature 15; 9. the Genres page (the genres half of "Tags and genres pages"), now plan.md Feature 16 (sketches in [archive/future-features-built.md](archive/future-features-built.md)).

Still to do, by a check of the code: the entry page has no direct status control (status changes only through the watch actions and the edit form); the picture editor has no position or zoom; actors without a picture create no task; trailers are accepted and picked only from YouTube; there is no Tags page (the Genres page is built, plan.md Feature 16, step 25, 2026-11-27).

---

## To do

Grouped by kind, smallest effort first within each group. Effort is a rough guess: **S** = frontend only, one place, a few specs; **M** = frontend and a small backend or data change, or a new page; **L** = a data model or design change, or several parts that must stay consistent.

### UI fixes
- **S, Where hiding is set today (check the labels):** movies and series in the full build's entry form (edit and add flow) and, since step 26, the Hidden item of the entry page's more menu; actors on the actor's own page (full build; the cast row shows the same options, see "Actor hide wording"); studios and networks next to the chip on the detail page (full build); tags and genres API only; composers and directors or creators have no hidden flag.
- **M, Position an actor's picture in the circle:** a control to drag or zoom an actor's picture inside the round frame (the cast rows, the Actors page and the picture dialog), so the face sits where you want it. The picture is one per actor (shared by all their roles), so the position can be stored on the actor's row as a few numbers (for example horizontal and vertical offset and zoom), not in a new table. A new table would only be needed if an actor could have several pictures. The position is shared like the picture is, so the same hidden-mode note applies (plan.md, Feature 3, residual risk 7).

### Feature expansion
- **M, Change the watch status on the entry page:** the status (Watchlist · Watching · Watched) can be changed right on an entry's page, without opening the edit form: from Watchlist to Watched, or to Watching (series only), or back to Watchlist. The add flow already has this control (a sliding Watchlist · Watching · Watched switch, Watching only for a series); the entry page would reuse it. Setting Watched or Watching must follow the existing rules: a movie logs a viewing, a series starts or finishes a watchthrough (see plan.md Feature 15, the library's quick actions), so the control and those actions stay consistent.
- **Quick actions from the library (context menu):** built in step 24, see [archive/future-features-built.md](archive/future-features-built.md).
- **Actor pictures, part 2:** built in step 25, see [archive/future-features-built.md](archive/future-features-built.md) and plan.md Feature 19.
- **L, Trailers from other sites (e.g. Dailymotion):** trailers are YouTube-only today: the database accepts only the 11-character YouTube key, TMDB's trailers are picked only when the site is YouTube, and the entry form asks for a YouTube link. Supporting other sites means storing the site with the key (a column and its check), picking TMDB's trailers for every supported site, accepting the matching links in the form, and embedding each site's player on the trailer dialog.

### New feature
- **Collections:** planned as step 28, plan.md Feature 20 (design approved 2026-11-27, branch `feature/collections`).
- **M, TMDB collection suggestion** (after collections): the preview and the comparison screen show TMDB's `belongs_to_collection` and offer, **unticked**, to add the entry to a local collection of that name (or to create one). Nothing is ever added without the user ticking it. Needs its own design: matching TMDB collection ids, per-mode caching, and a hidden local collection with that id (residual risks 1 and 4 again). The code reads no `belongs_to_collection` today.
- **L, Tags and genres pages, with hiding in each object's own view (the user's decision of 2026-11-26; the Genres page is built, plan.md Feature 16, so what is left is the Tags page, which can follow it):** hiding belongs to the object's own view: movies and series in their entry view, actors on their page, and now tags on a Tags page and genres on a Genres page (no hide switch on the entry page's chips). Each new page lists the existing tags or genres (by name, with how many entries use each one, and a link to the library filtered by it) and, in full mode only, sets one hidden or visible (the backend already accepts `PATCH /api/tags/{id}` and `/api/genres/{id}` with `{hidden}` in full sessions). Normal mode sees only the visible ones that visible entries use: a new endpoint with counts for each, so it needs the hidden-mode leak tests. Needs the top-bar links, the list rendering (can follow the Actors page), and a check of where hiding is set today for the other objects (studios and networks now hide next to the chip on the detail page; decide whether they get the same own-page treatment).

### Changed, not committed (needs your check on screen)
- **Entry page:** the poster above the facts, the two-column layout and the buttons beside the title are replaced by step 26 (the hero and tabs, plan.md Feature 18; on branch claude/entry-hero-tabs-17d23d until merged).
- **Tag and genre chips open the library:** a tag or genre on an entry's page links to the library filtered by it (`tag` / `genre` IN [name], shown as an Advanced condition).
- **Demo top bar on phones:** on a phone the demo's badge and menu take their own thin row below the bar (the bar may wrap); the page no longer gets wider than the phone. The real build's bar is unchanged.
- **Cast rows:** compact (Edit and Remove at the right on desktop, under the name on a phone); since step 26 on the entry page's Cast tab.
- **Library toolbar and Advanced panel:** the AND / OR toggle sits on the left border of its group and appears from two conditions up, with a sliding pill; the condition dropdowns are Material selects; quick filters and Type are hidden while the panel is open (sort and view switch stay); Type defaults to "All" with its label in the border; Type, Sort and the hidden toggle sit in the toolbar, with Type and Sort about 40 px high; on a phone Type takes a line of its own.
- **Title and search fields:** no box shadow around the field, so the outline is the only frame and the floating label sits in its gap.
- **Add flow:** saving a new entry closes the dialog and the library stays, reloaded with the new entry (only a series whose watchthrough did not start still opens its page).

### Decisions needed
- **Actor hide wording:** say "Hide this actor in all movies" on the actor's control, and keep the movie's cast row to "Remove from this movie". Confirm.
- **Keyboard on the Movie / Series control in the Add dialog:** Tab lands on the selected option, and the arrow keys switch. Pick one: (1) arrows switch, Enter confirms the step; (2) Enter switches to the focused option; (3) something else.
- **Toolbar and advanced panel:** confirm the AND / OR side, the hidden quick filters and Type while the panel is open, and Type on its own line on a phone. Say if any of this should differ.
