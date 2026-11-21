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

