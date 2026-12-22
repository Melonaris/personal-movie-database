# Changelog: full mode only

The entries about features only full mode has. The changelog page of a full session shows them merged into
[CHANGELOG.md](CHANGELOG.md) per version (appended under their section); a normal session never gets this file
(the server filters it, docs/architecture.md → "Changelog page").
CHANGELOG.md is the text of the GitHub release page: an entry about such a feature goes here, never there.

Same format as CHANGELOG.md: `## [x.y.z] - date`, `### Added|Changed|Fixed`, `- entry`. New entries go under
"Unreleased"; the page shows released versions only. The release script stamps only CHANGELOG.md: when this file has
entries under "Unreleased", give them the same version heading by hand on the release branch (docs/commands.md →
"Git flow").

## [Unreleased]

## [2.2.0] - 2026-12-22

### Added
- Series: the daily check for new episodes covers hidden series too; their messages are sent as private.

## [2.0.0] - 2026-12-21

### Added
- Top bar: Leave full mode goes back to normal mode on the same page, without a new login.

### Changed
- Full mode: applies to every app at once and ends by itself (after 30 minutes without use, 8 hours at the latest); open pages then switch to normal mode.

## [1.3.0] - 2026-12-01

### Changed
- Library: the "Only hidden" option is kept in the page address, so it survives a reload.

## [1.1.0] - 2026-12-01

### Added
- Full mode: a second password opens full mode, which also shows hidden entries, tags, genres, studios, networks, actors and collections; hidden items carry an eye-off mark.
- Hiding: hide or show an entry on its page, in the edit panel and while adding it; TMDB titles flagged adult or softcore start ticked as hidden.
- Hiding: hide or show tags, genres, studios, networks and actors from their pages and menus.
- Only hidden: an option on the library and on the Actors, Genres, Tags, Studios & Networks and Collections pages that lists only hidden items.
- Library: a Hidden sort that lists hidden entries first.
- Actors page: a mark on actors that are hidden or appear in hidden entries.
- Collections: hidden collections, chosen when one is created and kept apart from the others; hiding an entry that is in normal collections asks first.
- TMDB: the search also finds adult titles.
- Export and import: a full-mode export carries the hidden flags, and a full-mode import keeps them.
