#!/usr/bin/env bash
# Restores a dump made by backup.sh into the Postgres database in the Docker container.
#
#   scripts/restore.sh [--container NAME] [--yes] DUMP_FILE
#
# Defaults: container pmdb-db (or PMDB_CONTAINER). pg_restore runs with --clean --if-exists, so it REPLACES the
# current contents of the database; it asks for confirmation unless --yes is given. Stop the backend first.
# To restore into a fresh volume: `docker compose up -d` on an empty volume (the backend's migrations are part of
# the dump, so nothing else is needed), then run this script.
set -euo pipefail

container="${PMDB_CONTAINER:-pmdb-db}"
assume_yes=false
dump=""

while [ $# -gt 0 ]; do
  case "$1" in
    --container) container="${2:?--container needs a value}"; shift 2 ;;
    --yes|-y)    assume_yes=true; shift ;;
    -h|--help)   sed -n '2,9p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    -*) echo "Unknown argument: $1" >&2; exit 2 ;;
    *)  if [ -n "$dump" ]; then echo "Only one dump file can be given." >&2; exit 2; fi; dump="$1"; shift ;;
  esac
done

if [ -z "$dump" ]; then echo "Usage: scripts/restore.sh [--container NAME] [--yes] DUMP_FILE" >&2; exit 2; fi
if [ ! -f "$dump" ]; then echo "Dump file not found: $dump" >&2; exit 1; fi

export MSYS_NO_PATHCONV=1
export MSYS2_ARG_CONV_EXCL='*'

# docker.exe is a Windows program: on Git Bash it needs host paths like C:/..., not /c/... or /tmp/...
host_path() { if command -v cygpath >/dev/null 2>&1; then cygpath -m "$1"; else printf %s "$1"; fi; }

if ! docker inspect --format '{{.State.Running}}' "$container" 2>/dev/null | grep -q true; then
  echo "Container '$container' is not running." >&2
  exit 1
fi

if [ "$assume_yes" != true ]; then
  echo "This replaces ALL data in the database of container '$container' with the contents of $dump."
  read -r -p "Type 'yes' to continue: " answer
  if [ "$answer" != "yes" ]; then echo "Cancelled."; exit 1; fi
fi

tmp="/tmp/pmdb-restore-$$.dump"
docker cp "$(host_path "$dump")" "$container:$tmp"
# --no-owner: the dump's owner is whoever made it; objects belong to the container's database user.
status=0
docker exec "$container" sh -c "pg_restore -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" --clean --if-exists --no-owner --exit-on-error '$tmp'" || status=$?
docker exec "$container" rm -f "$tmp"

if [ "$status" -ne 0 ]; then echo "Restore failed (pg_restore exit code $status)." >&2; exit "$status"; fi
echo "Restore finished from: $dump"
