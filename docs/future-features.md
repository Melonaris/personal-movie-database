# Future features

Ideas for later. **Not planned yet and not to be built unless the user asks.** When one is picked, turn it into a step in [build-steps.md](build-steps.md) and add its design to [plan.md](plan.md).

All of them follow the usual rules: [architecture.md](architecture.md), hidden mode (nothing reachable only through a hidden entry may show up in normal mode), and the TMDB rule that TMDB never writes to an entry without the user choosing it.

---

**Status (checked against the code on 2026-11-27):** the built ideas are listed in [archive/future-features-built.md](archive/future-features-built.md) with their plan.md feature, and are no longer part of the To do list below. The Tags page is built too, but plan.md does not describe it yet (its Feature 16 covers only the Genres page).

Still to do, by a check of the code: the entry page has no direct status control (status changes only through the watch actions and the edit form); the picture editor has no position or zoom; trailers are accepted and picked only from YouTube.

---

## To do

Grouped by kind, smallest effort first within each group. Effort is a rough guess: **S** = frontend only, one place, a few specs; **M** = frontend and a small backend or data change, or a new page; **L** = a data model or design change, or several parts that must stay consistent.

### UI fixes
- **S, Where hiding is set today (check the labels):** movies and series in the full build's entry form (edit and add flow) and, since step 26, the Hidden item of the entry page's more menu; actors on the actor's own page (full build; the cast row shows the same options, see "Actor hide wording"); studios and networks next to the chip on the detail page (full build); composers and directors or creators have no hidden flag.
- **?, Where which funcitonalities are today:** check each page and modal so they only allow to to do thing that have to do with their concern not others.
- **M, Position an actor's picture in the circle:** a control to drag or zoom an actor's picture inside the round frame (the cast rows, the Actors page and the picture dialog), so the face sits where you want it. The picture is one per actor (shared by all their roles), so the position can be stored on the actor's row as a few numbers (for example horizontal and vertical offset and zoom), not in a new table. A new table would only be needed if an actor could have several pictures. The position is shared like the picture is, so the same hidden-mode note applies (plan.md, Feature 3, residual risk 7).
- **?, Multi-Character Actor Display:** Display actors that protray multiple characters in a movie more cleanly.
### Feature expansion
- **M, Change the watch status on the entry page:** the status (Watchlist · Watching · Watched) can be changed right on an entry's page, without opening the edit form: from Watchlist to Watched, or to Watching (series only), or back to Watchlist. The add flow already has this control (a sliding Watchlist · Watching · Watched switch, Watching only for a series); the entry page would reuse it. Setting Watched or Watching must follow the existing rules: a movie logs a viewing, a series starts or finishes a watchthrough (see plan.md Feature 15, the library's quick actions), so the control and those actions stay consistent.
- **L, Trailers from other sites (e.g. Dailymotion):** trailers are YouTube-only today: the database accepts only the 11-character YouTube key, TMDB's trailers are picked only when the site is YouTube, and the entry form asks for a YouTube link. Supporting other sites means storing the site with the key (a column and its check), picking TMDB's trailers for every supported site, accepting the matching links in the form, and embedding each site's player on the trailer dialog.
- **S, Breadcrumbs on subpages:** frontend only, one shared breadcrumb component. Rules:
  - **Entry:** `Library › Title` (fixed, no trail).
  - **Actor:** `Actors › Name` (fixed, no trail).
  - **Genres, tags, studios:** no breadcrumb (no deeper pages).
  - **Collection, as a trail:** collections can't loop, so moving down from a collection to one of its sub-collections only goes deeper. The trail keeps that path in navigation state: `Collections › Parent › Sub`. Opening a collection from anywhere else (an entry's Collections tab, the picker, a link) resets it to `Collections › Collection`. Clicking an earlier crumb goes there and cuts the trail. No trail after a deep link or in a new tab: `Collections › Collection`. No fold is needed, since the depth is the tree's depth.
- **L?, Create Collections:** Allow making collections which can contian other collections and entries within them (i.e. Marvel Movies, Teen Movies, etc.). Ask Claude where to put it if a separate page shoudl be made for collections or if its a different mode of the library.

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
