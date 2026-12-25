#!/usr/bin/env bash
# Merges the newest Hex into our branch, builds, publishes and pushes to our fork. When a step fails, nothing is
# published and the branch goes back to where it was.
source "$(dirname "$0")/env.sh"
[ "$(g branch --show-current)" = own ] || stop "Switch to the branch own."
[ -z "$(g status --porcelain --untracked-files=no)" ] || stop "Commit the changes first."
g fetch -q origin
if [ "$(g rev-list --count HEAD..origin/HEAD -- android)" = 0 ] && [ "${1:-}" != --again ]; then say "Already on the newest Hex for Android."; exit 0; fi
before=$(g rev-parse HEAD)
back() { code=$?; [ $code = 0 ] && return; g merge --abort 2>/dev/null || true; g reset -q --keep "$before"; echo "Stopped. Nothing was published, the branch is back at ${before:0:9}." >&2; }
trap back EXIT
# The merge is the newest commit, so the new version has a higher number.
g merge -q --no-edit origin/HEAD || { g diff --name-only --diff-filter=U; stop "These files changed on both sides."; }
"$own/build.sh"
"$own/publish.sh"
trap - EXIT
"$own/push.sh"
