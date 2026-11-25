# Future features

Ideas for later. **Not planned yet and not to be built unless the user asks.** When one is picked, turn it into a step in [build-steps.md](build-steps.md) and add its design to [plan.md](plan.md).

All of them follow the usual rules: [architecture.md](architecture.md), hidden mode (nothing reachable only through a hidden entry may show up in normal mode), and the TMDB rule that TMDB never writes to an entry without the user choosing it.

---

Built so far: 1. Actors list (cast), now plan.md Feature 5; 2. the composer (only the composer of feature 2's crew), now plan.md Feature 6; 3. the trailer, now plan.md Feature 7; 4. director and creator, now plan.md Feature 11; 5. studio and network, now plan.md Feature 12; 6. the Actors page, now plan.md Feature 13 (sketches in [archive/future-features-built.md](archive/future-features-built.md)).

---

## To do (fixes for later)

- **Demo top bar on phones:** in the demo builds the top bar needs about 519 px at 375 px wide (the DEMO badge and the Demo menu add about 150 px), so the page gets wider than the phone and Logout is squeezed; the real build fits (step 22.7, Session 83). Let the demo items wrap, shrink or move into the More menu.
- **Advanced filters panel:** fix the GUI component of the advanced filters (layout and behaviour need a pass).
- **Search and filter order:** rework the order of the search field, the filters and the related controls on the list page so they read in a sensible sequence.
