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
