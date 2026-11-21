# Future features

Ideas for later. **Not planned yet and not to be built unless the user asks.** When one is picked, turn it into a step in [build-steps.md](build-steps.md) and add its design to [plan.md](plan.md).

All of them follow the usual rules: [architecture.md](architecture.md), hidden mode (nothing reachable only through a hidden entry may show up in normal mode), and the TMDB rule that TMDB never writes to an entry without the user choosing it.

---

Built so far: 1. Actors list (cast), now plan.md Feature 5 (sketch in [archive/future-features-built.md](archive/future-features-built.md)).

## 2. Composer and other crew
Mention the composer (and possibly director, writers, director of photography) on an entry.

- **Source:** the same TMDB credits response as the cast. Crew members have a `department` and a `job`, e.g. "Original Music Composer", "Director", "Screenplay".
- **Preview and refresh screen:** a "Crew" section listing the key jobs found on TMDB, to tick like the cast.
- **Data model:** reuse `person` from feature 1, plus `entry_crew` (entry, person, job, department). Best built together with or after feature 1.
- **Search:** "composer is …", "director is …".
- **Hidden mode:** same rules as the cast.
- **Open decision:** which jobs to offer (suggestion: director, writers, composer, director of photography).

## 3. Trailer link
Show a link to the trailer on an entry.

- **Source:** TMDB `GET /movie/{id}/videos` and `GET /tv/{id}/videos` (or `append_to_response=videos`). Each video has a `site` (usually YouTube), a `key`, a `type` (Trailer, Teaser, Clip, …), a language and whether it's `official`.
- **Choice:** pick the official English trailer on YouTube if there is one, otherwise the first trailer, otherwise a teaser. Link as `https://www.youtube.com/watch?v=<key>`.
- **Storage:** either store the chosen video key on the entry (taken over through the preview and refresh screens like other TMDB values), or load it live when the entry page opens. *Suggestion: store it*, so it works offline and fits the "user chooses" rule.
- **Frontend:** a "Watch trailer" link that opens YouTube in a new tab. No embedded player, so no third-party content loads on its own.
- **No trailer:** many smaller or older titles have no videos on TMDB at all (checked: Heat has 17 videos, the small titles 615002 and 949983 have none). Some only have videos in other languages, only a teaser, or a YouTube video that was removed later. So the trailer is optional: no link shown when there is none (it's a `needs_input = false` field, so it never creates a task), a fallback to other languages, and the refresh screen can pick up a trailer added to TMDB later.
- **Open decision:** store the key or load live (suggestion: store).
