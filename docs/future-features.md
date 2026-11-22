# Future features

Ideas for later. **Not planned yet and not to be built unless the user asks.** When one is picked, turn it into a step in [build-steps.md](build-steps.md) and add its design to [plan.md](plan.md).

All of them follow the usual rules: [architecture.md](architecture.md), hidden mode (nothing reachable only through a hidden entry may show up in normal mode), and the TMDB rule that TMDB never writes to an entry without the user choosing it.

---

Built so far: 1. Actors list (cast), now plan.md Feature 5; 2. the composer (only the composer of feature 2's crew), now plan.md Feature 6 (sketches in [archive/future-features-built.md](archive/future-features-built.md)).

## 3. Trailer link
Show a link to the trailer on an entry.

- **Source:** TMDB `GET /movie/{id}/videos` and `GET /tv/{id}/videos` (or `append_to_response=videos`). Each video has a `site` (usually YouTube), a `key`, a `type` (Trailer, Teaser, Clip, …), a language and whether it's `official`.
- **Choice:** pick the official English trailer on YouTube if there is one, otherwise the first trailer, otherwise a teaser. Link as `https://www.youtube.com/watch?v=<key>`.
- **Storage:** either store the chosen video key on the entry (taken over through the preview and refresh screens like other TMDB values), or load it live when the entry page opens. *Suggestion: store it*, so it works offline and fits the "user chooses" rule.
- **Frontend:** a "Watch trailer" link that opens YouTube in a new tab. No embedded player, so no third-party content loads on its own.
- **No trailer:** many smaller or older titles have no videos on TMDB at all (checked: Heat has 17 videos, the small titles 615002 and 949983 have none). Some only have videos in other languages, only a teaser, or a YouTube video that was removed later. So the trailer is optional: no link shown when there is none (it's a `needs_input = false` field, so it never creates a task), a fallback to other languages, and the refresh screen can pick up a trailer added to TMDB later.
- **Open decision:** store the key or load live (suggestion: store).
