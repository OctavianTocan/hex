#!/usr/bin/env bash
# Merges the newest Hex into our branch, builds, publishes and pushes to our fork. When a step fails, nothing is
# published and the branch goes back to where it was.
source "$(dirname "$0")/env.sh"
opencode_themes=https://raw.githubusercontent.com/anomalyco/opencode/HEAD/packages/cli-rs/crates/ui/src/theme/generated/themes.json
[ "$(g branch --show-current)" = own ] || stop "Switch to the branch own."
[ -z "$(g status --porcelain --untracked-files=no)" ] || stop "Commit the changes first."
g fetch -q origin
g fetch -q fork
g merge-base --is-ancestor fork/own HEAD || stop "Our fork has commits that aren't here. Take them in first: git merge --ff-only fork/own"
if [ "$(g rev-list --count HEAD..origin/HEAD -- android)" = 0 ] && [ "${1:-}" != --again ]; then say "Already on the newest Hex for Android."; exit 0; fi
before=$(g rev-parse HEAD)
back() { code=$?; [ $code = 0 ] && return; g merge --abort 2>/dev/null || true; g checkout -q -- android/app/src/main/assets; g reset -q --keep "$before"; echo "Stopped. Nothing was published, the branch is back at ${before:0:9}." >&2; }
trap back EXIT
# The merge is the newest commit, so the new version has a higher number.
g merge -q --no-edit origin/HEAD || { g diff --name-only --diff-filter=U; stop "These files changed on both sides."; }
# New models of the Mac app and new themes of OpenCode's command line come along in the same commit.
node "$own/models.mjs"
cli=$(mktemp -d)/themes.json
if curl -fsSL --max-time 60 -o "$cli" "$opencode_themes"; then node "$own/themes.mjs" "$cli"; else say "OpenCode's themes could not be fetched: the last ones stay."; fi
# Without a merge the last commit may be on our fork already: then the lists get one of their own.
how=(--amend --no-edit); [ "$(g rev-parse HEAD)" != "$before" ] || how=(-m "Newest lists of models and themes")
g diff --quiet || { g commit -q "${how[@]}" -- android/app/src/main/assets; say "The lists of models or themes changed too."; }
"$own/build.sh"
"$own/publish.sh"
trap - EXIT
"$own/push.sh"
