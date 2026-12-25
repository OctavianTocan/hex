#!/usr/bin/env bash
# Pushes our branch to our fork. Never forced: update.sh merges, so what is there only grows.
source "$(dirname "$0")/env.sh"
g remote get-url fork >/dev/null 2>&1 || stop "There is no remote named fork."
gh=$(type -P gh)
g -c credential.https://github.com.helper= -c "credential.https://github.com.helper=!$gh auth git-credential" push -q fork own
say "Pushed"
