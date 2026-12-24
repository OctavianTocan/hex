#!/usr/bin/env bash
# Copies our branch to the private repository "backup", each time under a new name: an update rewrites our commits, and
# nothing there is ever overwritten. Nothing runs there.
source "$(dirname "$0")/env.sh"
g remote get-url backup >/dev/null 2>&1 || stop "There is no remote named backup."
gh=$(type -P gh)
g -c credential.https://github.com.helper= -c "credential.https://github.com.helper=!$gh auth git-credential" push -q backup "own:refs/heads/own-$(date -u +%Y.%m.%d-%H%M)"
say "Backed up"
