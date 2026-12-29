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
    current = dict(versionCode=code, versionName=name, notes=notes(f"{base}..HEAD"))
    return [current, *older[:19]]


if __name__ == "__main__":
    code, name = sys.argv[1:]
    print(json.dumps({"releases": history(json.load(sys.stdin), int(code), name)}, ensure_ascii=False))
