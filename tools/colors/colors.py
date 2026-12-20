#!/usr/bin/env python3
"""Colour guard (FV-06, task T18). Read-only: it only reads the repository.

Usage (from the repo root):
  python tools/colors/colors.py [base]     # base = the branch to compare with, default origin/main

A colour is a number in one file only: frontend/src/styles/_tokens.scss. The old screens still write theirs, so this
check compares with the base branch: the number of colour codes written in frontend/src/app/features/ may only go down.
It prints the files where the number went up.
"""
import re
import subprocess
import sys

ROOT = "frontend/src/app/features/"
KINDS = (".ts", ".html", ".scss")
# #rgb, #rgba, #rrggbb, #rrggbbaa, rgb(), rgba(), hsl(), hsla(). Not #id selectors, anchors or HTML entities.
COLOUR = re.compile(r"(?<![&\w/])#(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{3,4})(?![\w-])|\b(?:rgb|hsl)a?\(")


def git(*args):
    r = subprocess.run(["git", "-c", "core.quotepath=off", *args], capture_output=True)
    if r.returncode:
        sys.exit("git " + " ".join(args) + "\n" + r.stderr.decode("utf-8", "replace"))
    return r.stdout.decode("utf-8", "replace")


def watched(path):
    return path.startswith(ROOT) and path.endswith(KINDS) and not path.endswith(".spec.ts")


def count(text):
    return len(COLOUR.findall(text))


def colours(rev):
    """{path: number of colour codes} in the whole features/ folder at this revision."""
    out = git("grep", "-I", "-E", "#[0-9a-fA-F]{3}|(rgb|hsl)a?\\(", rev, "--", ROOT)
    found = {}
    for line in out.splitlines():
        path, _, text = line[len(rev) + 1:].partition(":")
        if watched(path):
            found[path] = found.get(path, 0) + count(text)
    return found


def judge(before, now):
    """(error or None, files where the number went up)."""
    up = sorted((p, before.get(p, 0), n) for p, n in now.items() if n > before.get(p, 0))
    a, b = sum(before.values()), sum(now.values())
    error = None
    if b > a:
        error = f"{b} couleurs écrites dans les écrans au lieu de {a} : ce nombre ne doit que baisser. " \
                "Utilisez les variables de frontend/src/styles/_tokens.scss (docs/core/FRONT-V2.md §5)."
    return error, up


def main():
    for s in (sys.stdout, sys.stderr):
        s.reconfigure(encoding="utf-8")
    ref = sys.argv[1] if len(sys.argv) > 1 else "origin/main"
    base = git("merge-base", ref, "HEAD").strip()
    before, now = colours(base), colours("HEAD")
    error, up = judge(before, now)
    print(f"Couleurs : {sum(now.values())} dans les écrans, {sum(before.values())} avant.")
    if error:
        for path, a, b in up:
            print(f"::error file={path},title=Couleurs::{path} : {b} au lieu de {a}")
        print("::error::" + error)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
