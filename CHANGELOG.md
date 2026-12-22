# Changelog

What is new in each version. A version's entries are also the text of its GitHub release page.
New entries go under "Unreleased"; the release script gives them the version and date.
1.1.0 is the first tagged version; its entries cover everything built before it.

## [Unreleased]

## [2.2.0] - 2026-12-22

### Added
- Series: once a day the app looks up the series that are not finished on TMDB and updates their episode counts and airing status when a new episode is out.
- Series: with a notification service set up, each new episode sends a message ("Yellowjackets: S4 E5 is out"), one row per series there.

### Changed
- Series: the first of these checks corrects the episode counts you already have once, also downwards, but never below where you are in a series.
- TMDB: adding or refreshing a series counts only the episodes that are out (from the day after they air), not the announced ones.

## [2.1.0] - 2026-12-21

### Changed
- The main color of the app is now set per installation instead of always being amber; without a setting the app is grey. The icon in the browser tab has the same color.
- A film slate is the app's new logo, in the top bar beside the name and as the browser tab icon.

## [2.0.1] - 2026-12-21

### Changed
- Database: the unused table of the old login is removed. Going back to 1.4.1 or older now needs a database backup.

## [2.0.0] - 2026-12-21

### Added
- Pages: an open page loads again by itself when you were logged out in the meantime, and comes back after the login.

### Changed
- Login: the app uses the shared login of all my apps; its own login page and password settings are gone.
- Logout: logs you out of every app.
- Ranking: the rounds come on the first visit of each day instead of after every login.

## [1.4.1] - 2026-12-06

### Changed
- Changelog: the list now goes back to version 1.1.0.

## [1.4.0] - 2026-12-06

### Added
- Changelog: the version at the bottom of the page opens the list of what is new in each version.

## [1.3.1] - 2026-12-05

### Fixed
- Footer: shows the version of the running app; before, it could show an older version number.

## [1.3.0] - 2026-12-01

### Added
- Footer: a bar at the bottom of every page with the app's version and the copyright year.

### Changed
- Browser tabs: the title names the page, as `<page> · PMDB`.

## [1.2.0] - 2026-12-01

### Added
- Adding titles: TMDB keywords appear as suggested tags when you add a title or compare it with TMDB; the first 15 are ticked, the rest are behind "Show more", and the ticked ones are saved as tags.

## [1.1.0] - 2026-12-01

### Added
- Library: one page for all movies and series with title search, quick filters (All, Watchlist, Watching, Watched), a type filter, sorting, paging, and a list or poster view.
- Library: an Advanced panel to search any field with nested AND / OR conditions, and saved searches.
- Library: a context menu on each title with quick actions (mark as watched, add a viewing, next episode or season, update progress), with Undo.
- Adding titles: search TMDB, check each value, preview and save; or add a title by hand.
- Adding titles: add one entry, several in a row, or a new collection together with its content.
- Adding titles: a warning when a title or TMDB id is already in the library.
- Adding titles: adding a title as Watched asks for the day you last watched it.
- TMDB: refresh an entry from TMDB and compare it field by field; nothing is overwritten without your choice.
- Entry page: a header with poster and actions, tabs for Overview, Cast, Similar, Watch log and Collections, and a breadcrumb back to the library.
- Entry page: add and remove tags in place, and edit everything in a side panel.
- Entry page: trailers from YouTube and Dailymotion, played in the app.
- Entry page: up to 20 YouTube Shorts per entry in your own order, also added while creating an entry; the player starts at 50% volume and doesn't autoplay.
- Entry page: a Similar tab with the titles TMDB recommends, their details, and Add to library.
- Fields: every field can have a value or be marked unknown; a field left empty becomes a task.
- Watch tracking: log viewings and rewatches of movies, and watchthroughs of series with season and episode progress.
- Tasks: the entries with missing fields, a quick-fill mode that goes through them one by one, and Refresh from TMDB.
- Tasks: actors without a picture, with TMDB's photo to pick or "Leave empty".
- Cast: actors from TMDB with their characters, voice roles and pictures; an actor with several roles on one title is shown once.
- Actors: an Actors page with search, sort and a list or card view, and a page per actor with their titles.
- Crew: composer, directors of movies and creators of series, from TMDB or typed in, and searchable.
- Labels: Genres, Tags, and Studios & Networks pages with entry counts and links to the filtered library.
- Collections: your own collections of movies and series, with sub-collections and poster covers.
- Ranking: rank watched titles by putting five at a time in order; each gets a score and a certainty. Replaces the manual 1 to 10 rating.
- Ranking: scores follow a bell curve with 6.0 in the middle of the list, shown from 1.1 to 9.9, adjustable with `APP_RANKING_SCORE_MEDIAN` and `APP_RANKING_SCORE_SPREAD`.
- Trash: deleted entries can be restored or deleted for good.
- Export and import: the whole library as a JSON file.
- Login: password login; a session ends after 8 hours or when the browser is closed.
- Look: the dark "Cinema night" design, also on phones.
- Demo: a demo with made-up data to try the app.
