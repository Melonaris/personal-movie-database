# Future features

Ideas for later. **Not planned yet and not to be built unless the user asks.** When one is picked, turn it into a step in [build-steps.md](build-steps.md) and add its design to [plan.md](plan.md).

All of them follow the usual rules: [architecture.md](architecture.md), hidden mode (nothing reachable only through a hidden entry may show up in normal mode), and the TMDB rule that TMDB never writes to an entry without the user choosing it.

---

Built so far: 1. Actors list (cast), now plan.md Feature 5; 2. the composer (only the composer of feature 2's crew), now plan.md Feature 6; 3. the trailer, now plan.md Feature 7 (sketches in [archive/future-features-built.md](archive/future-features-built.md)).

---

## 4. Director

One director per entry, taken from the same TMDB credits as the composer (crew member with job `Director`). Could follow Feature 6 (composer) almost 1:1: own table or a shared crew-person table, candidates on the TMDB preview, a difference on the comparison screen, filterable.
- **Open question, series:** TMDB rarely has one director for a show (it changes per episode); it has `created_by`. Store the creator for series, or leave the field empty?
- Widens the step 15 decision "only the composer, no other crew"; needs the user's agreement and a plan.md feature when picked.

## 5. Studio / network

TMDB `production_companies` (movies and series) and `networks` (series only). A list per entry, more like genres than like the composer.
- **Noisy data:** TMDB lists every co-producer and financier; show only the first one or two, or let the user pick which to keep.
- For series, the network (HBO, Netflix, ...) is often the more useful value.
- Worth it mainly for browsing and filtering ("all A24 films"); hidden mode applies like for actors and genres.

## 6. Actors page (browse all actors)

A `/people` page in the nav: browse and search all actors by name, each row linking to the existing person page (`/people/:id`, Feature 5 D1, which already lists the actor's entries and sets the picture). Today an actor can only be reached through one of their entries. Mostly frontend; `GET /api/people?q=&limit=` (D2) already searches actors the session can see. Best built after step 18 so it gets the new style from the start.
- **Sorting:** by name only, or also by number of entries ("who do I watch most")? The count is a new aggregate: in normal mode it counts only visible, live entries and hidden actors are never listed (Criteria query with `VisibilitySpecs`; leak test with hidden data seeded).
- **Paging:** casts add up to hundreds of actors; the current endpoint has a `limit` but no paging (pages or infinite scroll).
- **Pictures in the list:** each picture loads from its URL's host, so a list page means many outside requests. Options: lazy-load, show on request like the actor suggestions (R55b), or only for actors with a picture.
- **Actors without entries** (after a permanent delete) don't exist in normal mode; full mode could list them for tidying up (extra scope, `.full` files only).
- **Maybe:** set the picture from the list; a "no picture yet" filter to work through the gaps.

---

## To do (fixes for later)

- **Advanced filters panel:** fix the GUI component of the advanced filters (layout and behaviour need a pass).
- **Search and filter order:** rework the order of the search field, the filters and the related controls on the list page so they read in a sensible sequence.
