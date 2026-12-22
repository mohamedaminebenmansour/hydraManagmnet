#!/usr/bin/env python3
"""Checks that every place named in docs/core/WHERE-TO-CHANGE.md still exists (GitHub, job « impact-map »). Read-only.

Usage (from the repo root):  python tools/where/where.py
A page that names a file that moved is worse than no page: it is believed. When this fails, correct the page.
"""
import pathlib
import re
import sys

PAGE = "docs/core/WHERE-TO-CHANGE.md"
ROOTS = {
    "B": "backend/src/main/java/tn/hydra",
    "T": "backend/src/test/java/tn/hydra",
    "F": "frontend/src/app",
    "S": "frontend/src/styles",
}


def places(text):
    """`B/cash/Name.java` or `docs/…`: every path between back quotes that starts with a known root."""
    found = re.findall(r"`((?:B|T|F|S|docs|tools)/[^`\s]+)`", text)
    return [(p, ROOTS[p[0]] + p[1:] if p[1] == "/" else p) for p in found]


def missing(text, root="."):
    return [name for name, path in places(text) if not (pathlib.Path(root) / path).exists()]


if __name__ == "__main__":
    page = pathlib.Path(PAGE).read_text(encoding="utf-8")
    lost = missing(page)
    for name in lost:
        print(f"::error::{PAGE} names {name}, which does not exist. Correct the page.")
    print(f"Where to change: {len(places(page))} places checked, {len(lost)} missing.")
    sys.exit(1 if lost else 0)
