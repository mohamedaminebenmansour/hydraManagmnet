#!/usr/bin/env python3
"""Guards of « easy to change » (T47, docs/core/EASY-TO-CHANGE.md). Read-only: it only reads the repository.

Usage (from the repo root):
  python tools/guards/guards.py [base]     # base = the branch to compare with, default origin/main

There is no list of exceptions: what exists on the base branch is accepted, nothing new is added. Refused:
  1. two modules that start to use each other in both directions (BE-01);
  2. one more controller that reads the database itself (BE-03);
  3. more PrimeNG pieces used directly in the screens, when HYDRA has its own;
  4. more fixed sizes (text, spaces, corners) in the screens, when _tokens.scss has them.
"""
import re
import subprocess
import sys

BACK = "backend/src/main/java/tn/hydra/"
SCREENS = "frontend/src/app/features/"
# Only pieces with a replacement. A new one is added here when HYDRA has its own. « dialog » waits for the owner: hydra-panel kind="window" replaces it, but a test says it is not counted.
OWN = {"button": "hydra-button", "tag": "hydra-status", "select": "hydra-pick", "inputnumber": "hydra-money-input",
       "datepicker": "hydra-date-input", "inputtext": "<input class=\"hy-input\"> dans hydra-field",
       "confirmdialog": "AskService", "drawer": "hydra-panel"}
PIECE = re.compile(r"""from ['"]primeng/(%s)['"]""" % "|".join(OWN))
SIZE = re.compile(r"(?<![\w-])(?:font-size|padding|margin|gap|border-radius)(?:-(?:top|right|bottom|left))?\s*:([^;}\"'`]*)")
# 1 to 3 px are lines, 999 px is a round end: no token for them.
NUMBER = re.compile(r"(?<![\w.-])(?!999px)(?:[4-9]|\d{2,})(?:\.\d+)?px")


def git(*args, ok=(0,)):
    r = subprocess.run(["git", "-c", "core.quotepath=off", *args], capture_output=True)
    if r.returncode not in ok:
        sys.exit("git " + " ".join(args) + "\n" + r.stderr.decode("utf-8", "replace"))
    return r.stdout.decode("utf-8", "replace")


def lines(rev, pattern, root):
    for line in git("grep", "-I", "-E", pattern, rev, "--", root, ok=(0, 1)).splitlines():
        path, _, text = line[len(rev) + 1:].partition(":")
        yield path, text


def module_links(found):
    """{(module, module it uses)} from (path, line)."""
    out = set()
    for path, text in found:
        parts = path[len(BACK):].split("/")
        if len(parts) < 2 or text.startswith("package") or text.lstrip().startswith(("*", "//", "/*")):
            continue
        out |= {(parts[0], other) for other in re.findall(r"\btn\.hydra\.([a-z]+)\.", text) if other != parts[0]}
    return out


def both_ways(links):
    return {(a, b) for a, b in links if a < b and (b, a) in links}


def sizes(text):
    return sum(len(NUMBER.findall(value)) for value in SIZE.findall(text))


def total(found, count):
    out = {}
    for path, text in found:
        n = count(text)
        if n and not path.endswith(".spec.ts"):
            out[path] = out.get(path, 0) + n
    return out


def measure(rev):
    return {"pairs": both_ways(module_links(lines(rev, r"tn\.hydra\.[a-z]+\.", BACK))),
            "sql": {p for p, _ in lines(rev, r"\b(JdbcTemplate|EntityManager|[A-Z][A-Za-z]*Repository)\b", BACK) if p.endswith("Controller.java")},
            "pieces": total(lines(rev, "primeng/", SCREENS), lambda t: len(PIECE.findall(t))),
            "sizes": total(lines(rev, "[0-9]px", SCREENS), sizes)}


def judge(before, now):
    """French messages; an empty list = nothing to say."""
    out = [f"Les modules « {a} » et « {b} » s'utilisent maintenant dans les deux sens : l'un ne peut plus changer sans l'autre. "
           "Gardez un seul sens : un événement (DomainEventService) ou une interface dans le module du bas (BE-01)."
           for a, b in sorted(now["pairs"] - before["pairs"])]
    out += [f"{p} lit la base lui-même : mettez la requête dans une classe …Query ou …Service (BE-03)." for p in sorted(now["sql"] - before["sql"])]
    for key, words in (("pieces", "pièces PrimeNG utilisées directement dans les écrans. Utilisez celles de shared/ui et shared/forms : "
                                  + ", ".join(f"{k} → {v}" for k, v in OWN.items())),
                       ("sizes", "tailles fixes (texte, espaces, coins) dans les écrans. Utilisez les variables de frontend/src/styles/_tokens.scss")):
        a, b = sum(before[key].values()), sum(now[key].values())
        if b > a:
            up = [f"{p} (+{n - before[key].get(p, 0)})" for p, n in sorted(now[key].items()) if n > before[key].get(p, 0)]
            out.append(f"{b} au lieu de {a} {words}. Ce nombre ne doit que baisser. Fichiers : {', '.join(up)}")
    return out


def main():
    for s in (sys.stdout, sys.stderr):
        s.reconfigure(encoding="utf-8")
    base = git("merge-base", sys.argv[1] if len(sys.argv) > 1 else "origin/main", "HEAD").strip()
    before, now = measure(base), measure("HEAD")
    for key, words in (("pairs", "Modules liés dans les deux sens"), ("sql", "Contrôleurs qui lisent la base"),
                       ("pieces", "Pièces PrimeNG remplaçables dans les écrans"), ("sizes", "Tailles fixes dans les écrans")):
        a, b = (sum(m[key].values()) if isinstance(m[key], dict) else len(m[key]) for m in (before, now))
        print(f"{words} : {b}, {a} avant.")
    problems = judge(before, now)
    for p in problems:
        print("::error title=Facile à changer::" + p)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
