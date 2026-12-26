"""The server tests in several parts, played at the same time by several computers of GitHub (T203).

  python tools/checks/halves.py 1 2     # the first of two parts: one class on each line, for surefire.includesFile

A class goes to its part by a print of its name, so nobody keeps a list and a new class is always in one part, once.
The classes are taken in the order of their print, one for each part in turn: the parts have the same number.
Abstract classes and helpers without a test are left out, as Maven does.
"""
import hashlib
import re
import sys

from pathlib import Path

TESTS = Path(__file__).resolve().parents[2] / "backend/src/test/java"
NAME = re.compile(r"^(Test.*|.*(Test|Tests|TestCase))\.java$")   # the names Maven looks for


def is_played(path):
    if not NAME.match(path.name):
        return False
    text = path.read_text(encoding="utf-8")
    return bool(re.search(r"@(Test|ParameterizedTest|RepeatedTest|TestFactory)\b", text)) and not re.search(r"^\s*(public\s+)?abstract\s+class\s", text, re.M)


def classes():
    return [p.relative_to(TESTS).as_posix() for p in TESTS.rglob("*.java") if is_played(p)]


def part(names, number, parts):
    ordered = sorted(names, key=lambda n: hashlib.sha256(n.encode()).hexdigest())
    return ordered[number - 1::parts]


if __name__ == "__main__":
    number, parts = int(sys.argv[1]), int(sys.argv[2])
    if not 1 <= number <= parts:
        sys.exit("part " + sys.argv[1] + " of " + sys.argv[2] + " does not exist")
    print("\n".join(part(classes(), number, parts)))
