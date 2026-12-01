#!/bin/sh
# Releases with git flow, and the Docker image of a version (docs/commands.md -> "Git flow").
#   sh scripts/release.sh all     <x.y.z>   the whole release: start, finish, push main + develop + tag, push the image
#   sh scripts/release.sh start   <x.y.z>   release/x.y.z from develop (needs a clean tree)
#   sh scripts/release.sh finish  <x.y.z>   merge into main, tag vX.Y.Z on main, merge back into develop, build the image
#   sh scripts/release.sh image   <x.y.z>   (re)build the image of an existing tag
#   sh scripts/release.sh publish <x.y.z>   push main, develop and the tag to GitHub, then the image to ghcr.io
# The image is built from the tag's own files (git archive), not from the working tree, as pmdb-app:x.y.z and
# pmdb-app:x.y (plus the same two tags under $REGISTRY_IMAGE) with the labels org.opencontainers.image.version / .revision.
# Only `all` and `publish` push anything. They need `gh` signed in with the write:packages scope (see docs/commands.md).
set -e

REGISTRY_IMAGE=${REGISTRY_IMAGE:-ghcr.io/melonaris/pmdb-app}
REGISTRY_HOST=${REGISTRY_IMAGE%%/*}

cmd=$1
version=$2
case "$cmd" in all|start|finish|image|publish) ;; *) echo "usage: sh scripts/release.sh all|start|finish|image|publish <x.y.z>" >&2; exit 2 ;; esac
case "$version" in
  [0-9]*.[0-9]*.[0-9]*) ;;
  *) echo "give the version as x.y.z (no leading v), e.g. 1.3.0" >&2; exit 2 ;;
esac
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

build_image() {
  if ! git rev-parse --verify --quiet "refs/tags/$tag" >/dev/null; then
    echo "No tag $tag." >&2
    exit 1
  fi
  revision=$(git rev-parse "$tag^{commit}")
  echo "Building pmdb-app:$version from $tag ($revision) ..."
  git archive --format=tar "$tag" | docker build --target runtime \
    -t "pmdb-app:$version" -t "pmdb-app:$minor" \
    -t "$REGISTRY_IMAGE:$version" -t "$REGISTRY_IMAGE:$minor" \
    --label "org.opencontainers.image.version=$version" \
    --label "org.opencontainers.image.revision=$revision" -
  echo "Built pmdb-app:$version and pmdb-app:$minor."
}

publish() {
  check_publish_access
  git rev-parse --verify --quiet "refs/tags/$tag" >/dev/null || { echo "No tag $tag." >&2; exit 1; }
  docker image inspect "$REGISTRY_IMAGE:$version" >/dev/null 2>&1 || { echo "No local image $REGISTRY_IMAGE:$version; run: sh scripts/release.sh image $version" >&2; exit 1; }
  echo "Pushing main, develop and $tag to origin ..."
  git push origin main develop "$tag"
  echo "Pushing the image to $REGISTRY_HOST ..."
  gh_cli auth token | docker login "$REGISTRY_HOST" -u "$(gh_cli api user --jq .login)" --password-stdin
  docker push "$REGISTRY_IMAGE:$version"
  docker push "$REGISTRY_IMAGE:$minor"
  echo "Published $tag and $REGISTRY_IMAGE:$version (and :$minor)."
}

case "$cmd" in
  start)
    need_clean_develop
    git flow release start "$version"
    echo "On release/$version. Only fixes, the version note in docs/progress.md and the like go here; then: sh scripts/release.sh finish $version"
    ;;
  finish)
    git flow release finish -m "Release $version" "$version"
    build_image
    echo "Done locally; nothing is pushed. To publish: sh scripts/release.sh publish $version"
    ;;
  image)
    build_image
    ;;
  publish)
    publish
    ;;
  all)
    need_clean_develop
    check_publish_access
    git flow release start "$version"
    git flow release finish -m "Release $version" "$version"
    build_image
    publish
    ;;
esac
