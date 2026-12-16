#!/usr/bin/env python3
"""Change-impact finder for HYDRA. Read-only: it only reads source files.

Usage (from the repo root):
  python tools/impact/impact.py map            > docs/core/IMPACT-MAP.md   # regenerate the table map
  python tools/impact/impact.py who <word>     # every place that uses a table, column, endpoint or class

"map" lists every table created by a Flyway migration and, for each one, the backend
modules that read it and the ones that write it (insert / update / delete). A table
written by more than one module is a propagation risk: changing it can break the other.
The result is generated, never edited by hand, so it cannot go stale: CI checks it.
"""
import re
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "backend/src/main/java/tn/hydra"
MIGR = ROOT / "backend/src/main/resources/db/migration"
FRONT = ROOT / "frontend/src/app"


def tables():
    found = {}
    for f in sorted(MIGR.glob("V*__*.sql"), key=lambda p: int(p.name[1:].split("__")[0])):
        sql = f.read_text(encoding="utf-8", errors="ignore").lower()
        for t in re.findall(r"create\s+table\s+(?:if\s+not\s+exists\s+)?(?:public\.)?([a-z_][a-z0-9_]*)", sql):
            found.setdefault(t, f.name.split("__")[0])
        for t in re.findall(r"drop\s+table\s+(?:if\s+exists\s+)?(?:public\.)?([a-z_][a-z0-9_]*)", sql):
            found.pop(t, None)
    return found


def module_of(path):
    return path.relative_to(JAVA).parts[0]


def build_map():
    tabs = tables()
    reads, writes = defaultdict(set), defaultdict(set)
    for f in JAVA.rglob("*.java"):
        src = f.read_text(encoding="utf-8", errors="ignore").lower()
        mod = module_of(f)
        for t in tabs:
            if not re.search(rf"\b{t}\b", src):
                continue
            if re.search(rf"(insert\s+into|update|delete\s+from)\s+{t}\b", src):
                writes[t].add(mod)
            if re.search(rf"(from|join)\s+{t}\b", src) or re.search(rf'@table\(\s*name\s*=\s*"{t}"', src):
                reads[t].add(mod)
    out = [
        "# Carte d'impact des tables (générée)",
        "",
        "Générée par `python tools/impact/impact.py map`. **Ne pas modifier à la main.**",
        "Méthode : `docs/core/CHANGE-IMPACT.md`.",
        "",
        "⚠ = table écrite par plus d'un module métier : toute modification doit vérifier chaque module écrivain.",
        "`config` n'écrit que les données de démarrage et de démo ; il n'est pas compté dans le risque.",
        "",
        "| Table | Créée | Écrite par | Lue par | Risque |",
        "|---|---|---|---|---|",
    ]
    for t in sorted(tabs):
        w, r = sorted(writes[t]), sorted(reads[t] - writes[t])
        real = [m for m in w if m != "config"]  # config only seeds demo / bootstrap data
        risk = "⚠" if len(real) > 1 else ("orpheline" if not w and not r else "")
        out.append(f"| `{t}` | {tabs[t]} | {', '.join(w) or '—'} | {', '.join(r) or '—'} | {risk} |")
    return "\n".join(out) + "\n"


def who(word):
    pat = re.compile(rf"\b{re.escape(word)}\b", re.IGNORECASE)
    groups = [("Migrations", MIGR, "*.sql"), ("Backend", JAVA, "*.java"),
              ("Front", FRONT, "*.ts"), ("Front (html)", FRONT, "*.html")]
    total = 0
    for title, base, glob in groups:
        hits = defaultdict(list)
        for f in base.rglob(glob):
            for n, line in enumerate(f.read_text(encoding="utf-8", errors="ignore").splitlines(), 1):
                if pat.search(line):
                    hits[f.relative_to(ROOT).as_posix()].append(n)
        if hits:
            print(f"\n## {title} ({len(hits)} fichiers)")
            for p, lines in sorted(hits.items()):
                print(f"- {p}:{','.join(map(str, lines[:8]))}{' …' if len(lines) > 8 else ''}")
            total += len(hits)
    print(f"\n{total} fichiers touchés par « {word} ».")


if __name__ == "__main__":
    if len(sys.argv) >= 2 and sys.argv[1] == "map":
        sys.stdout.reconfigure(encoding="utf-8", newline="\n")
        sys.stdout.write(build_map())
    elif len(sys.argv) == 3 and sys.argv[1] == "who":
        sys.stdout.reconfigure(encoding="utf-8", newline="\n")
        who(sys.argv[2])
    else:
        print(__doc__)
        sys.exit(1)
