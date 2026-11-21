# Prompt: actors (cast) for movies and series

Paste everything below the line into a new session in this repo.

---

You are the coordinator for a new feature in the Personal Movie Database: **actors (cast) on movies and series**.
Follow `CLAUDE.md` exactly (coordinator loop, one subagent per step, working rules, commits). Read first:
`CLAUDE.md`, `docs/plan.md` (Feature 1 fields and tasks, Feature 3 hidden mode, Feature 4 TMDB, Data model,
Backup & export), `docs/architecture.md` (all of it, especially "Hidden filtering", "Normal and full build" and
"Checklist: adding a new field"), `docs/progress.md`, and feature 1 in `docs/future-features.md` (this prompt replaces
it where they differ).

## Goal

When I add or refresh a movie or series from TMDB, I can pick actors from its cast and attach them to the entry, each
with the character they play. The entry page shows the chosen actors with a picture. Actors are stored once and shared
by all entries.

## What I want

1. **Source:** TMDB's credits, which need the **details** request, not the search result: `append_to_response=credits`
   for movies, `aggregate_credits` for series (all seasons; an actor can have several `roles`, each with a character and
   an episode count). Show the **first 20 actors by billing order** (`order`, 0 = first-billed). (I said IMDb; it is TMDB.)
2. **Selection with checkboxes** on the TMDB preview (add flow) and on the refresh comparison screen (for existing
   entries). Each row: name, character, a checkbox to attach. Nothing is ticked by default, in line with "TMDB never
   writes without the user choosing it".
3. **Several characters per actor:** an actor can play more than one character in the same movie or series. Each
   character is its own row to tick.
4. **Voice role:** each selected role has a "Voice" checkbox for actors who only voice an animated character. Suggestion:
   pre-tick it when TMDB's character text says "(voice)" and strip that suffix from the stored character name; I can
   change both.
5. **Tables:**
   - an actor table: TMDB person id (unique, nullable for later manual actors), name, image URL, hidden
   - a link table between entries and actors: entry, actor, character name, voice flag, billing order (and the episode
     count for series if TMDB gives one). One row per role, so the same actor can appear several times on one entry.
6. **Picture by URL:** I can give an actor a picture by entering an image URL; the actor is then shown with that
   picture everywhere. Without a picture, a stand-in graphic is shown, and **clicking it opens the URL input**. Changing
   and removing the URL must also be possible. Accept only `http`/`https` URLs with a sane length limit; render with
   `referrerpolicy="no-referrer"`; a broken image falls back to the stand-in.
7. **Hiding an actor:** I can hide an actor, like a tag or genre today. Hidden mode rules apply in full:
   - in normal mode a hidden actor doesn't exist anywhere: not on entry pages, not in suggestions, not in search, and any
     person endpoint answers exactly like an unknown id
   - an actor reachable only through hidden entries doesn't show up in normal mode either
   - the hide action is full-mode only: its endpoint goes into a `@FullAccessOnly` controller, its UI only into designated
     `.full` files with a normal stand-in, and the build check stays green (add new markers to it if needed)
8. **Editing on the entry page:** remove an attached role, change its character name or voice flag.
9. **Export and import** include actors (with picture URL and hidden flag) and roles, so a backup round trip keeps them.
   Deleting an entry (trash, then final delete) removes its roles; actors stay.

## Decide with me before building

Ask me these (with your suggestion) together with the design approval in step 1 below:
- a person page listing all my entries with an actor (suggestion: yes, linked from the entry page)
- an "actor is …" condition in the search builder (suggestion: yes)
- whether TMDB's profile photo is offered as a one-click picture suggestion besides entering a URL (suggestion: ask me)
- whether I can add an actor by hand on entries without TMDB (suggestion: later)

## How to proceed

1. **Design first:** write the feature into `docs/plan.md` (new feature section, data model, hidden mode rules, export)
   and add a new step to `docs/build-steps.md` with the next free step number, sub-tasks, model and effort (suggestion:
   opus, high), tests and done criteria, plus the step in `docs/progress.md`. Show me the design and the open decisions
   and **wait for my approval** before any code.
2. **Build** with one subagent per step, as `CLAUDE.md` describes. Tests are written with each sub-task: the hidden-mode
   leak cases (`HiddenModeLeakTest`, `WRITE_ENDPOINT_TESTS`), TMDB fixtures for credits (record real responses as the
   README describes; include a movie with an actor in two roles and an animated title with voice roles), export/import
   round trip, the frontend specs for both build variants.
3. **Review after implementing:** when the step's done criteria are verified, run a full read-only review of the
   feature's code (backend and frontend) against `CLAUDE.md`, `docs/plan.md` and `docs/architecture.md`, with hidden mode
   and the normal/full build as top priority. Write the findings to `docs/review-<date>-actors.md`, grouped into waves
   with model and effort, the same way as step 11. **Stop and ask me** which findings to apply, then apply the approved
   ones (one subagent per wave, commits `review R<n>: <what>`), with both test suites green after each wave.

**Done when:** I can tick actors and roles (with voice) on the preview and refresh screens, the entry page shows them
with pictures or the clickable stand-in, a hidden actor never appears in normal mode, export/import keeps everything,
all tests and the build check are green, and the review's approved findings are applied.
