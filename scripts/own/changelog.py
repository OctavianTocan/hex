"""Build the offline history from published releases and this build's Android notes."""
from datetime import datetime, timezone
import json
from pathlib import Path
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[2]


def git(*args):
    return subprocess.check_output(["git", "-C", ROOT, *args], text=True)


def notes(revisions):
    # Keep upstream commit bodies, merge messages and commit subjects out of the app.
    # A clone of the fork can have origin/HEAD pointing to own itself.
    log = git("log", "--no-merges", "--format=%b", revisions, "--not", "--glob=refs/remotes/*/dev", "--", "android")
    return list(dict.fromkeys(line[2:].strip() for line in log.splitlines()
                              if line.startswith("- ") and line[2:].strip()))


# Written by hand for the next build, for people who only use h4x. The first line says which build it comes after, so that
# it is never used twice: `after: 29977539`. Then lines starting with `- New: `, `- Better: ` or `- Fixed: `.
NEXT = ROOT / "scripts/own/release-notes.md"
# Builds that went out without notes. What is said here is what was in them.
LATE = {29977232: ["Better: Suggestions stay when you delete back into a word, and come up again after a space.",
                   "Better: The grammar number stays still while you type, and grammar and rewrite buttons are larger.",
                   "Fixed: \"doesnt\" and similar slips are corrected at the space, not only at the full stop.",
                   "Fixed: A word that looks quite different is offered instead of put in by itself."]}


def notes_now(previous, base):
    if NEXT.exists():
        head, *lines = [line for line in NEXT.read_text().splitlines() if line.strip()]
        if head == f"after: {previous}":
            found = [line[2:].strip() for line in lines if line.startswith("- ")]
            if len(found) != len(lines) or not all(n.startswith(("New: ", "Better: ", "Fixed: ")) for n in found):
                raise ValueError("release-notes.md: every line starts with '- New: ', '- Better: ' or '- Fixed: '")
            return found
    found = notes(f"{base}..HEAD")
    if not found:
        raise ValueError(f"This build has no notes. Write scripts/own/release-notes.md, starting with 'after: {previous}'")
    return found


def legacy():
    # Before the feed recorded release names, 'news' identified individual
    # commits by author time. Only these verified builds seed the migration.
    for ref in ("dc8d701ed", "b45750e1e", "5d8e1cd4f", "c3dde90cd",
                "88bd7e48d", "f6ba3abfa", "9add956c4", "ac13bd05d"):
        code = int(git("show", "-s", "--format=%ct", ref)) // 60
        stamp = datetime.fromtimestamp(code * 60, timezone.utc).strftime("%Y.%m.%d-%H%M")
        yield dict(versionCode=code, versionName=f"0.2.4-{stamp}", notes=notes(f"{ref}^..{ref}"))


def published_history(feed):
    previous = feed["versionCode"]
    if "revision" in feed:
        base = feed["revision"]
        if not isinstance(base, str) or len(base) != 40 or any(c not in "0123456789abcdef" for c in base):
            raise ValueError("Invalid published revision")
        older = [dict(versionCode=n["code"], versionName=n["name"], notes=n["notes"])
                 for n in feed["news"] if "name" in n]
    else:
        base = "dc8d701ed"
        older = list(legacy())
    older = [dict(r, notes=r["notes"] or LATE.get(r["versionCode"], [])) for r in older]
    if not older or (older[0]["versionCode"], older[0]["versionName"]) != (previous, feed["versionName"]):
        raise ValueError("Published release doesn't match its changelog")
    if int(git("show", "-s", "--format=%ct", base)) // 60 != previous:
        raise ValueError("The published revision and build number disagree")
    return previous, base, older


def history(feed, code, name):
    previous, base, older = published_history(feed)
    git("merge-base", "--is-ancestor", base, "HEAD")
    if code == previous and git("rev-parse", base) == git("rev-parse", "HEAD"):
        return older
    if code <= previous or int(git("show", "-s", "--format=%ct", "HEAD")) // 60 != code:
        raise ValueError("Release build must be newer than the published build")
    current = dict(versionCode=code, versionName=name, notes=notes_now(previous, base))
    return [current, *older[:19]]


if __name__ == "__main__":
    code, name = sys.argv[1:]
    print(json.dumps({"releases": history(json.load(sys.stdin), int(code), name)}, ensure_ascii=False))
