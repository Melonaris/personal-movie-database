#!/bin/sh
# Releases with git flow, and the Docker image of a version (docs/commands.md -> "Git flow").
#   sh scripts/release.sh all     <x.y.z>   the whole release: start, finish, push main + develop + tag, push the image, GitHub release page
#   sh scripts/release.sh start   <x.y.z>   release/x.y.z from develop (needs a clean tree)
#   sh scripts/release.sh finish  <x.y.z>   merge into main, tag vX.Y.Z on main, merge back into develop, build the image
#   sh scripts/release.sh image   <x.y.z>   (re)build the image of an existing tag
#   sh scripts/release.sh publish <x.y.z>   push main, develop and the tag to GitHub, the image to ghcr.io, then the release page
#   sh scripts/release.sh notes   <x.y.z>   only the GitHub release page of a pushed tag (if that last step failed)
# `all`, `start` and `finish` refuse a version that already exists (local tag, tag on origin, image in the registry);
# `all` and `start` refuse a tree with uncommitted changes; `publish` never overwrites a published image.
# The release edits no files for the version (the app shows the container's APP_VERSION), only CHANGELOG.md: on
# release/x.y.z the "Unreleased" entries get the version and date (one commit). Those entries become the text of the
# GitHub release page; `all`, `start`, `finish` and `publish` refuse a version without any.
# The image is built from the tag's own files (git archive), not from the working tree, as pmdb-app:x.y.z and
# pmdb-app:x.y (plus the same two tags under $REGISTRY_IMAGE) with the labels org.opencontainers.image.version / .revision.
# Only `all` and `publish` push anything (`notes` creates only the release page). They need `gh` signed in with the write:packages scope (see docs/commands.md).
set -e

REGISTRY_IMAGE=${REGISTRY_IMAGE:-ghcr.io/melonaris/pmdb-app}
REGISTRY_HOST=${REGISTRY_IMAGE%%/*}

cmd=$1
version=$2
case "$cmd" in all|start|finish|image|publish|notes) ;; *) echo "usage: sh scripts/release.sh all|start|finish|image|publish|notes <x.y.z>" >&2; exit 2 ;; esac
if ! printf '%s\n' "$version" | grep -qE '^[0-9]+\.[0-9]+\.[0-9]+$'; then
  echo "give the version as x.y.z (no leading v), e.g. 1.3.0" >&2
  exit 2
fi
export GIT_MERGE_AUTOEDIT=no   # git flow's merges take their default messages, no editor
minor=${version%.*}
tag="v$version"

gh_cli() {
  if command -v gh >/dev/null 2>&1; then gh "$@"; else "/c/Program Files/GitHub CLI/gh.exe" "$@"; fi
}

need_clean_develop() {
  if [ "$(git branch --show-current)" != "develop" ]; then
    echo "Start from the develop branch (git checkout develop)." >&2
    exit 1
  fi
  if [ -n "$(git status --porcelain --untracked-files=no)" ]; then
    echo "The working tree has uncommitted changes; commit or set them aside first." >&2
    exit 1
  fi
}

check_publish_access() {
  if ! git remote get-url origin >/dev/null 2>&1; then
    echo "No remote 'origin'." >&2
    exit 1
  fi
  if ! gh_cli auth status 2>&1 | grep -q 'write:packages'; then
    echo "gh is not signed in with the write:packages scope. Run once:  gh auth refresh -h github.com -s write:packages" >&2
    exit 1
  fi
}

registry_login() {
  gh_cli auth token | docker login "$REGISTRY_HOST" -u "$(gh_cli api user --jq .login)" --password-stdin
}

# Is this version's image in the registry? (Without a login a private image counts as absent; publish checks again.)
image_published() { docker manifest inspect "$REGISTRY_IMAGE:$version" >/dev/null 2>&1; }

need_new_version() {
  if git rev-parse --verify --quiet "refs/tags/$tag" >/dev/null; then
    echo "Version $version already exists (tag $tag)." >&2
    exit 1
  fi
  if git remote get-url origin >/dev/null 2>&1; then
    remote_tag=$(git ls-remote --tags origin "refs/tags/$tag") || { echo "Cannot ask origin whether $tag exists." >&2; exit 1; }
    if [ -n "$remote_tag" ]; then
      echo "Version $version already exists (tag $tag on origin)." >&2
      exit 1
    fi
  fi
  if image_published; then
    echo "Version $version already exists ($REGISTRY_IMAGE:$version in the registry)." >&2
    exit 1
  fi
}

build_image() {
  if ! git rev-parse --verify --quiet "refs/tags/$tag" >/dev/null; then
    echo "No tag $tag." >&2
    exit 1
  fi
  revision=$(git rev-parse "$tag^{commit}")
  echo "Building pmdb-app:$version from $tag ($revision) ..."
  git -c core.autocrlf=false -c core.eol=lf archive --format=tar "$tag" | docker build --target runtime \
    -t "pmdb-app:$version" -t "pmdb-app:$minor" \
    -t "$REGISTRY_IMAGE:$version" -t "$REGISTRY_IMAGE:$minor" \
    --label "org.opencontainers.image.version=$version" \
    --label "org.opencontainers.image.revision=$revision" -
  echo "Built pmdb-app:$version and pmdb-app:$minor."
}

# --- Changelog (CHANGELOG.md) and the GitHub release page ----------------------------------------------------------

# The lines under "## [<name>]" in the changelog text on stdin, up to the next "## " heading.
changelog_section() {
  awk -v h="## [$1]" '{ sub(/\r$/, "") } /^## / { on = (index($0, h) == 1); next } on' | sed '/./,$!d'
}

# notes_in <commit> <name>: that section of the changelog as committed there.
notes_in() { git show "$1:CHANGELOG.md" 2>/dev/null | changelog_section "$2"; }

# Does that section hold at least one entry (a line starting with "- ")?
has_notes() { notes_in "$1" "$2" | grep '^- ' >/dev/null; }

need_unreleased_notes() {
  if ! has_notes HEAD Unreleased; then
    echo "CHANGELOG.md has no entries under \"## [Unreleased]\": write what is new in $version there and commit it first." >&2
    exit 1
  fi
}

need_version_notes() {
  if ! has_notes "$1" "$version"; then
    echo "CHANGELOG.md on $1 has no entries under \"## [$version]\"; they become the GitHub release notes." >&2
    exit 1
  fi
}

# On release/x.y.z: what was "Unreleased" becomes this version, below a new empty "Unreleased".
date_changelog() {
  changelog="$(git rev-parse --show-toplevel)/CHANGELOG.md"
  awk -v h="## [$version] - $(date +%Y-%m-%d)" '{ print } /^## \[Unreleased\]/ && !done { print ""; print h; done = 1 }' \
    "$changelog" > "$changelog.tmp"
  mv "$changelog.tmp" "$changelog"
  git commit -q -m "Changelog for $version" -- "$changelog"
}

# The release page on GitHub, with the version's changelog entries as the tag has them. An existing page stays as it is.
release_page() {
  if gh_cli release view "$tag" >/dev/null 2>&1; then
    echo "The GitHub release $tag exists already; left as it is."
    return
  fi
  if ! notes_in "$tag" "$version" | gh_cli release create "$tag" --verify-tag --title "$tag" --notes-file -; then
    echo "The GitHub release page was not created. Retry only that step: sh scripts/release.sh notes $version" >&2
    exit 1
  fi
  echo "Created the GitHub release $tag."
}

# An entry merged into develop while the release was open can land under the released heading there: say so.
check_merged_changelog() {
  if [ "$(notes_in develop "$version")" != "$(notes_in "$tag" "$version")" ]; then
    echo "Check CHANGELOG.md on develop: \"## [$version]\" differs from the tag. Entries that are not in this release belong under \"## [Unreleased]\" (fix it on a feature branch)." >&2
  fi
}

publish() {
  check_publish_access
  git rev-parse --verify --quiet "refs/tags/$tag" >/dev/null || { echo "No tag $tag." >&2; exit 1; }
  need_version_notes "$tag"
  docker image inspect "$REGISTRY_IMAGE:$version" >/dev/null 2>&1 || { echo "No local image $REGISTRY_IMAGE:$version; run: sh scripts/release.sh image $version" >&2; exit 1; }
  registry_login
  if image_published; then
    echo "$REGISTRY_IMAGE:$version is already published; a published version is never overwritten." >&2
    exit 1
  fi
  echo "Pushing main, develop and $tag to origin ..."
  git push origin main develop "$tag"
  echo "Pushing the image to $REGISTRY_HOST ..."
  docker push "$REGISTRY_IMAGE:$version"
  docker push "$REGISTRY_IMAGE:$minor"
  echo "Published $tag and $REGISTRY_IMAGE:$version (and :$minor)."
  release_page
}

case "$cmd" in
  start)
    need_clean_develop
    need_unreleased_notes
    need_new_version
    git flow release start "$version"
    date_changelog
    echo "On release/$version. Only fixes, the version note in docs/progress.md and the like go here; then: sh scripts/release.sh finish $version"
    ;;
  finish)
    need_new_version
    need_version_notes "release/$version"
    git flow release finish -m "Release $version" "$version"
    check_merged_changelog
    build_image
    echo "Done locally; nothing is pushed. To publish: sh scripts/release.sh publish $version"
    ;;
  image)
    build_image
    ;;
  publish)
    publish
    ;;
  notes)
    git rev-parse --verify --quiet "refs/tags/$tag" >/dev/null || { echo "No tag $tag." >&2; exit 1; }
    need_version_notes "$tag"
    release_page
    ;;
  all)
    need_clean_develop
    need_unreleased_notes
    check_publish_access
    registry_login
    need_new_version
    git flow release start "$version"
    date_changelog
    git flow release finish -m "Release $version" "$version"
    build_image
    publish
    ;;
esac
