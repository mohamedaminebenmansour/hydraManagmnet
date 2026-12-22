"""Which GitHub checks a change needs (T53). Used by .github/workflows/ci.yml, job `impact-map`.

  python tools/checks/checks.py [base]     # base = the branch to compare with, default origin/main

Writes `code=true|false` and `screens=true|false`. In doubt the answer is true: a check too many costs minutes,
a check too few lets an error reach `main`.
  code     the tests of the server and of the front: everything except documents;
  screens  the robot that opens every page: everything except documents, tests, tools and the real server (deploy/).
"""
import subprocess
import sys

from pathlib import PurePosixPath


def is_document(path):
    """Read by people and AI only: no test and no build opens it."""
    return path.endswith(".md") or path.startswith("docs/")


def changes_no_screen(path):
    """The robot of the screens does not run this file."""
    return (is_document(path) or path.startswith(("backend/src/test/", "tools/", "deploy/"))
            or (path.startswith("frontend/src/") and PurePosixPath(path).name.endswith(".spec.ts")))


def needed(files):
    """Nothing found = something is wrong with the comparison: run everything."""
    return {"code": not files or not all(map(is_document, files)),
            "screens": not files or not all(map(changes_no_screen, files))}


def changed(base):
    # --no-renames: a file moved out of the code counts as code too.
    out = subprocess.run(["git", "-c", "core.quotepath=off", "diff", "--name-only", "--no-renames", base + "...HEAD"],
                         capture_output=True, text=True, encoding="utf-8", check=True).stdout
    return [line for line in out.splitlines() if line]


if __name__ == "__main__":
    for name, value in needed(changed(sys.argv[1] if len(sys.argv) > 1 else "origin/main")).items():
        print(f"{name}={str(value).lower()}")
