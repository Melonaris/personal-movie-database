# Prompt: trailer on the entry page

Paste everything below the line into a new session in this repo.

---

You are the coordinator for a new feature in the Personal Movie Database: **a trailer for movies and series, played
on the entry page**. Follow `CLAUDE.md` exactly (coordinator loop, one subagent per step, working rules, commits). Read
first: `CLAUDE.md`, `docs/plan.md` (Feature 1 fields and tasks, Feature 4 TMDB, Data model, Backup & export),
`docs/architecture.md` (especially "Normal and full build" and "Checklist: adding a new field", item 7 for TMDB values),
`docs/progress.md`, and feature 3 in `docs/future-features.md` (this prompt replaces it where they differ: the trailer
plays on the site instead of only linking to YouTube).

## Goal

When TMDB has a trailer for a movie or series, the app stores it with the entry, and the entry's detail page has a
"Trailer" button that opens an overlay playing the trailer right there.

## What I want

1. **Source:** TMDB videos (`append_to_response=videos` on the details request, or `/movie/{id}/videos` and
   `/tv/{id}/videos`). Pick the official English trailer on YouTube if there is one, otherwise the first YouTube
   trailer, otherwise a YouTube teaser, falling back to other languages. Only YouTube (`site = "YouTube"`).
2. **Storage:** store the trailer on the entry (the YouTube video key; build the URLs from it, never store HTML or a
   free URL). It's a TMDB value like the others: shown on the preview (add flow) and on the refresh comparison screen,
   taken over only when I tick it, so a trailer added to TMDB later, or a removed one, can be updated there. Optional:
   `needs_input = false`, never a task. Follow the field checklist in `docs/architecture.md`, including item 7 (TMDB) and
   item 8 (export/import).
3. **Trailer button and overlay** on the detail page, only when the entry has a trailer:
   - clicking opens an overlay (dialog) with the video in an iframe: `https://www.youtube-nocookie.com/embed/<key>?autoplay=1`
   - the iframe is created only when the overlay opens and removed when it closes, so nothing from YouTube loads before
     I click and playback stops on close
   - closes with a close button, Escape and a click on the backdrop; focus moves into the dialog and back to the button
   - the iframe gets `allow="autoplay; encrypted-media; picture-in-picture; fullscreen"`, `allowfullscreen`, and a
     referrer policy YouTube accepts (`strict-origin-when-cross-origin`; YouTube refuses embeds without a referrer)
   - a small "Open on YouTube" link in the overlay, for videos whose owner disabled embedding
   - responsive 16:9, usable on a phone
4. **Security:** the key is validated (YouTube keys are 11 characters of `[A-Za-z0-9_-]`) in the backend and the
   frontend builds the URL through Angular's sanitizer for that one fixed host only. If the app sends a
   Content-Security-Policy by then, allow `frame-src https://www.youtube-nocookie.com` and nothing more.
5. **Manual entries:** I can paste a YouTube link or key on the entry form for entries without TMDB; the backend
   extracts and validates the key.

## Decide with me before building

Ask me these (with your suggestion) together with the design approval in step 1 below:
- whether the overlay autoplays (suggestion: yes, it opens on a click anyway)
- whether the list or poster cards also get a small trailer icon (suggestion: no, detail page only)

## How to proceed

1. **Design first:** write the feature into `docs/plan.md` (Feature 4 and the data model) and add a new step to
   `docs/build-steps.md` with the next free step number, sub-tasks, model and effort (suggestion: sonnet, medium), tests
   and done criteria, plus the step in `docs/progress.md`. Show me the design and the open decisions and **wait for my
   approval** before any code.
2. **Build** with one subagent per step, as `CLAUDE.md` describes. Tests are written with each sub-task: the choice
   rule against recorded TMDB fixtures (a title with many videos such as Heat, the small titles 615002 and 949983 with
   none, one with only a teaser or only another language), key validation, `FieldPlumbingTest`, export/import round
   trip, and frontend specs for the overlay (no iframe before opening, removed after closing, Escape closes) in both
   build variants.
3. **Review after implementing:** when the step's done criteria are verified, run a full read-only review of the
   feature's code (backend and frontend) against `CLAUDE.md`, `docs/plan.md` and `docs/architecture.md`, including the
   embed's security (URL building, sanitizer use, iframe attributes). Write the findings to
   `docs/review-<date>-trailer.md`, grouped into waves with model and effort, the same way as step 11. **Stop and ask
   me** which findings to apply, then apply the approved ones (one subagent per wave, commits `review R<n>: <what>`),
   with both test suites green after each wave.

**Done when:** an entry added or refreshed from a TMDB title with a trailer has it stored, the detail page's Trailer
button opens the overlay and plays it on the site, nothing from YouTube loads before the click, titles without a
trailer show no button, export/import keeps the trailer, all tests and the build check are green, and the review's
approved findings are applied.
