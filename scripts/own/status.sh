#!/usr/bin/env bash
# Says whether the phones are offered our newest version, and Hex's newest is in it.
source "$(dirname "$0")/env.sh"
g fetch -q origin
published=$(curl -fsS "${address}latest.json" | sed -n 's/.*"versionCode": \([0-9]*\).*/\1/p')
here=$(( $(g log -1 --format=%ct) / 60 ))
echo "Our commits:      $(g rev-list --count --no-merges origin/HEAD..HEAD)"
echo "New from Hex:     $(g rev-list --count HEAD..origin/HEAD -- android)"
echo "Built here:       $here"
echo "Phones are given: $published"
[ "$published" = "$here" ] && echo "Up to date with this checkout" || echo "Not published yet"
