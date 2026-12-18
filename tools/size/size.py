#!/usr/bin/env python3
"""File-size guard (BE-04, FE-08, task T13). Read-only: it only reads the repository.

Usage (from the repo root):
  python tools/size/size.py [base]     # base = the branch to compare with, default origin/main

Compared with the base, for every source file that changed:
  - a file of at most 800 lines may not pass 800 lines;
  - a file already over 800 lines may shrink, never grow;
  - a file that passes 400 lines gets a warning only.
There is no list of exceptions: the base branch itself is the reference, so the limit of a big file goes down by
itself each time the file gets smaller.
"""
import subprocess
import sys

WARN, MAX = 400, 800
ROOTS = ("backend/src/main/java/", "frontend/src/")
KINDS = (".java", ".ts", ".html", ".scss")


def git(*args, ok=(0,)):
    r = subprocess.run(["git", "-c", "core.quotepath=off", *args], capture_output=True)
    if r.returncode not in ok:
        sys.exit("git " + " ".join(args) + "\n" + r.stderr.decode("utf-8", "replace"))
    return r.stdout.decode("utf-8", "replace")


def watched(path):
    return path.startswith(ROOTS) and path.endswith(KINDS) and not path.endswith(".spec.ts")


def count(rev, path):
    return len(git("show", f"{rev}:{path}").splitlines())


def changed(base):
    """(old path or None, new path) of each watched file; a renamed file keeps its old size as reference."""
    out = git("diff", "--name-status", "-z", "-M", "--diff-filter=AMR", base, "HEAD").split("\0")
    i = 0
    while i < len(out) - 1:
        status = out[i]
        if status.startswith("R"):
            old, new, i = out[i + 1], out[i + 2], i + 3
        else:
            old, new, i = (None if status == "A" else out[i + 1]), out[i + 1], i + 2
        if watched(new):
            yield old, new


def judge(before, now):
    """Returns (level, French message) or None when there is nothing to say."""
    if now > MAX and before > MAX and now > before:
        return "error", f"{now} lignes au lieu de {before} : ce fichier dépasse déjà {MAX} lignes, il ne doit plus grossir. " \
                        "Mettez le nouveau code dans une nouvelle classe ou un nouveau composant."
    if now > MAX >= before:
        return "error", f"{now} lignes : la limite est de {MAX}. Découpez ce fichier en plusieurs fichiers courts."
    if MAX >= now > WARN >= before:
        return "warning", f"{now} lignes : au-delà de {WARN}, découpez ce fichier si possible."
    return None


def main():
    for s in (sys.stdout, sys.stderr):
        s.reconfigure(encoding="utf-8")
    ref = sys.argv[1] if len(sys.argv) > 1 else "origin/main"
    base = git("merge-base", ref, "HEAD").strip()
    errors = files = 0
    for old, new in changed(base):
        files += 1
        found = judge(count(base, old) if old else 0, count("HEAD", new))
        if found:
            errors += found[0] == "error"
            print(f"::{found[0]} file={new},title=Taille de fichier::{new} : {found[1]}")
    print(f"Taille : {files} fichier(s) modifié(s) contrôlé(s), {errors} refusé(s).")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
