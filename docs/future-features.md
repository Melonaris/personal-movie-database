# Future features

Ideas for after the current build (steps 1–11). **Not planned yet and not to be built unless the user asks.** When one is picked, turn it into a step in [build-steps.md](build-steps.md) and add its design to [plan.md](plan.md).

All of them follow the usual rules: [architecture.md](architecture.md), hidden mode (nothing reachable only through a hidden entry may show up in normal mode), and the TMDB rule that TMDB never writes to an entry without the user choosing it.

---

## 1. Actors list (cast) — built in step 13
**Moved to [plan.md](plan.md) → Feature 5 (built in step 13, 2026-11-21), which replaces this sketch where they differ** (e.g. no "show more" yet, photos only as a preview in the picture input, decision D3). Kept here for the history.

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
