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
