#!/bin/sh
# Releases with git flow, and the Docker image of a version (docs/commands.md -> "Git flow").
#   sh scripts/release.sh start  <x.y.z>   release/x.y.z from develop (needs a clean tree)
#   sh scripts/release.sh finish <x.y.z>   merge into main, tag vX.Y.Z on main, merge back into develop, build the image
#   sh scripts/release.sh image  <x.y.z>   (re)build the image of an existing tag
# The image is built from the tag's own files (git archive), not from the working tree, as pmdb-app:x.y.z and
# pmdb-app:x.y with the labels org.opencontainers.image.version / .revision. Nothing is pushed.
set -e
cmd=$1
version=$2
case "$cmd" in start|finish|image) ;; *) echo "usage: sh scripts/release.sh start|finish|image <x.y.z>" >&2; exit 2 ;; esac
case "$version" in
  [0-9]*.[0-9]*.[0-9]*) ;;
  *) echo "give the version as x.y.z (no leading v), e.g. 1.3.0" >&2; exit 2 ;;
esac
minor=${version%.*}
tag="v$version"

build_image() {
  if ! git rev-parse --verify --quiet "refs/tags/$tag" >/dev/null; then
    echo "No tag $tag." >&2
    exit 1
  fi
  revision=$(git rev-parse "$tag^{commit}")
  echo "Building pmdb-app:$version from $tag ($revision) ..."
  git archive --format=tar "$tag" | docker build --target runtime \
    -t "pmdb-app:$version" -t "pmdb-app:$minor" \
    --label "org.opencontainers.image.version=$version" \
    --label "org.opencontainers.image.revision=$revision" -
  echo "Built pmdb-app:$version and pmdb-app:$minor."
}

case "$cmd" in
  start)
    if [ -n "$(git status --porcelain --untracked-files=no)" ]; then
      echo "The working tree has uncommitted changes; commit or set them aside first." >&2
      exit 1
    fi
    git flow release start "$version"
    echo "On release/$version. Only fixes, the version note in docs/progress.md and the like go here; then: sh scripts/release.sh finish $version"
    ;;
  finish)
    git flow release finish -m "Release $version" "$version"
    build_image
    echo "Done locally; nothing is pushed. To publish: git push origin main develop $tag"
    ;;
  image)
    build_image
    ;;
esac
