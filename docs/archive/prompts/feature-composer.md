# Prompt: composer on movies and series

Paste everything below the line into a new session in this repo.

---

You are the coordinator for a new feature in the Personal Movie Database: **a composer on each movie or series**.
Follow `CLAUDE.md` exactly (coordinator loop, one subagent per step, working rules, commits). Read first:
`CLAUDE.md`, `docs/plan.md` (Feature 1 fields and tasks, Feature 3 hidden mode, Feature 4 TMDB, Data model,
Backup & export), `docs/architecture.md` (all of it, especially "Hidden filtering", "Normal and full build" and
"Checklist: adding a new field"), `docs/progress.md`, and feature 2 in `docs/future-features.md` (this prompt replaces
it where they differ: only the composer, no other crew).

## Goal

An entry can name its composer. Composers are stored once in their own table and shared by all entries; the entry
points to its composer with a foreign key.

## What I want

1. **Tables:** a composer table (name, TMDB person id unique and nullable, so composers can also be entered by hand)
   and a nullable foreign key on the entry table pointing to it. One composer per entry. This is my decision, not a
   shared person table with the actors.
2. **Source:** TMDB's credits from the details request (`append_to_response=credits` for movies, `aggregate_credits`
   for series), crew with job "Original Music Composer" (check in recorded fixtures which jobs TMDB really uses for
   music, e.g. "Music"). If the actors feature already fetches credits, reuse that request instead of adding another.
3. **Preview and refresh:** the composer is a TMDB value like the others: shown on the preview (add flow) and on the
   refresh comparison screen, taken over only when I tick it. When TMDB lists several composers, I pick one of them.
   The composer is optional: it never creates a task (`needs_input = false`) and can be left empty.
4. **Entry form and detail page:** set or change the composer by hand, with suggestions from existing composers
   (typing a new name creates a composer). The detail page shows it.
5. **Search:** "composer is …" in the search builder, and composer as a sortable or listable field if it fits the
   existing field system.
6. **Hidden mode:** a composer that only appears on hidden entries must not show up in normal mode anywhere
   (suggestions, search values, counts). Every new query takes the `SessionContext` (`VisibilitySpecs`), and the new
   endpoints get normal-mode tests with hidden data seeded.
7. **Export and import** include the composer, so a backup round trip keeps it.

## Decide with me before building

Ask me these (with your suggestion) together with the design approval in step 1 below:
- whether a composer can be hidden on its own, like tags and genres (suggestion: yes, same pattern: `@FullAccessOnly`
  endpoint, UI only in `.full` files)
- how the composer fits the field system: the field metadata today knows column fields and labels; pick the closest
  reading (a single-reference field) and show me how it appears in `/api/fields`, the form and the search
- what happens to a composer no entry uses any more (suggestion: keep it, so suggestions still know it)

## How to proceed

1. **Design first:** write the feature into `docs/plan.md` (new feature section, data model, hidden mode rules, export)
   and add a new step to `docs/build-steps.md` with the next free step number, sub-tasks, model and effort (suggestion:
   opus, medium), tests and done criteria, plus the step in `docs/progress.md`. Follow the field checklist in
   `docs/architecture.md` and say where it doesn't fit a foreign-key field. Show me the design and the open decisions
   and **wait for my approval** before any code.
2. **Build** with one subagent per step, as `CLAUDE.md` describes. Tests are written with each sub-task: the hidden-mode
   leak cases (`HiddenModeLeakTest`, `WRITE_ENDPOINT_TESTS`), `FieldPlumbingTest`, TMDB fixtures with zero, one and
   several composers, export/import round trip, the frontend specs for both build variants.
3. **Review after implementing:** when the step's done criteria are verified, run a full read-only review of the
   feature's code (backend and frontend) against `CLAUDE.md`, `docs/plan.md` and `docs/architecture.md`, with hidden mode
   as top priority. Write the findings to `docs/review-<date>-composer.md`, grouped into waves with model and effort, the
   same way as step 11. **Stop and ask me** which findings to apply, then apply the approved ones (one subagent per wave,
   commits `review R<n>: <what>`), with both test suites green after each wave.

**Done when:** I can take the composer over from TMDB or set it by hand, the entry points to one composer row, search
finds entries by composer, a composer of only hidden entries never shows in normal mode, export/import keeps it, all
tests and the build check are green, and the review's approved findings are applied.
