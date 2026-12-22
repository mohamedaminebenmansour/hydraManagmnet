#!/usr/bin/env python3
"""The first command of every AI and every person on HYDRA. Read-only.

Usage (from the repo root):
  python tools/hydra/hydra.py now            # where the work is: branch, open pull requests, tasks in progress, last notes, what is next
  python tools/hydra/hydra.py also [base]    # what my change may touch: files to look at, tests to run (base: origin/main)
  python tools/hydra/hydra.py also <file>…   # the same before changing anything, for the files I plan to change
  python tools/hydra/hydra.py check [base]   # GitHub: refuses a change that forgot a MUST of links.json, and a link that points nowhere

Three sources, from the surest to the weakest:
  MUST / LOOK   written links (tools/hydra/links.json), with the reason
  USES          read in the code: who uses the changed class, the tests that name it, who reads the tables it writes
  HISTORY       files that often changed in the same commit: a hint only
"""
import collections
import fnmatch
import json
import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
LINKS = ROOT / "tools/hydra/links.json"
CODE = ("backend/src/", "frontend/src/")
BIG_COMMIT = 20      # a commit with more files says nothing about which files belong together
MIN_TOGETHER = 3
MIN_SHARE = 0.5


def git(*args, ok=True):
    r = subprocess.run(["git", "-c", "core.quotepath=off", *args], capture_output=True, cwd=ROOT)
    if ok and r.returncode:
        sys.exit("git " + " ".join(args) + "\n" + r.stderr.decode("utf-8", "replace"))
    return r.stdout.decode("utf-8", "replace")


def tracked():
    return git("ls-files", "--cached", "--others", "--exclude-standard").splitlines()


def match(path, pattern):
    """`*` stays inside a folder, `**` crosses folders."""
    rx = re.escape(pattern).replace(r"\*\*/", "(?:.*/)?").replace(r"\*\*", ".*").replace(r"\*", "[^/]*")
    return re.fullmatch(rx, path) is not None


def links():
    return json.loads(LINKS.read_text(encoding="utf-8"))["links"]


# ---- written links ----

def written(changed, rules):
    """(level, rule, targets not changed) for each rule that a changed file wakes up."""
    out = []
    for r in rules:
        if any(match(c, p) for c in changed for p in r["when"]):
            left = [t for t in r["also"] if not any(match(c, t) for c in changed)]
            if left:
                out.append((r["level"], r, left))
    return sorted(out, key=lambda x: x[0] != "MUST")


def dead_links(rules, files):
    """A pattern that matches no file: the file moved, the link is wrong."""
    return [(r["why"], p) for r in rules for p in r["when"] + r["also"] if not any(match(f, p) for f in files)]


# ---- read in the code ----

def uses(changed, files):
    """class or component → the files that name it, tests apart."""
    names = {}
    for c in changed:
        stem = pathlib.PurePosixPath(c).name
        if c.endswith(".java") and "/main/java/" in c:
            names[c] = re.compile(rf"\b{re.escape(stem[:-5])}\b")
        elif c.startswith("frontend/src/app/") and c.endswith(".ts") and not c.endswith(".spec.ts"):
            names[c] = re.compile(rf"from\s+'[^']*/{re.escape(stem[:-3])}'")
    code, tests = collections.defaultdict(set), collections.defaultdict(set)
    if not names:
        return code, tests
    for f in files:
        if not f.startswith(CODE) or not f.endswith((".java", ".ts")) or not (ROOT / f).exists():
            continue
        text = (ROOT / f).read_text(encoding="utf-8", errors="ignore")
        for c, rx in names.items():
            if f != c and rx.search(text):
                (tests if "/src/test/" in f or f.endswith(".spec.ts") else code)[c].add(f)
    return code, tests


def near_tests(changed, files):
    """A database test often calls the page address and never names the class: show the tests of the same folder."""
    folders = {str(pathlib.PurePosixPath(c).parent).replace("/main/java/", "/test/java/") for c in changed if "/main/java/" in c}
    folders |= {str(pathlib.PurePosixPath(c).parent) for c in changed if c.startswith("frontend/")}
    return {f for f in files if f.endswith(("Test.java", ".spec.ts")) and str(pathlib.PurePosixPath(f).parent) in folders}


def table_readers(changed):
    """table written by a changed file → the other modules that read it."""
    sys.path.insert(0, str(ROOT / "tools/impact"))
    import impact
    wrote = collections.defaultdict(set)
    names = impact.tables()
    for c in changed:
        if c.endswith(".java") and "/main/java/" in c and (ROOT / c).exists():
            text = (ROOT / c).read_text(encoding="utf-8", errors="ignore").lower()
            for t in names:
                if re.search(rf"(insert\s+into|update|delete\s+from)\s+{t}\b", text):
                    wrote[t].add(impact.module_of(ROOT / c))
    out = {}
    for f in impact.JAVA.rglob("*.java") if wrote else ():
        text = f.read_text(encoding="utf-8", errors="ignore").lower()
        for t in wrote:
            mod = impact.module_of(f)
            if mod not in wrote[t] and mod != "config" and re.search(rf"(from|join)\s+{t}\b", text):
                out.setdefault(t, set()).add(mod)
    return out


# ---- history ----

def commits(rev="HEAD", limit=600):
    out = []
    for block in git("log", rev, "--no-merges", f"-{limit}", "--name-only", "--format=tformat:%x00", ok=False).split("\0"):
        files = [f for f in block.splitlines() if f.startswith(CODE)]
        if 1 < len(files) <= BIG_COMMIT:
            out.append(files)
    return out


def together(changed, history, files):
    seen, pair = collections.Counter(), collections.defaultdict(collections.Counter)
    for c in history:
        for a in c:
            seen[a] += 1
            if a in changed:
                pair[a].update(b for b in c if b != a)
    out, alive = {}, set(files)
    for a, others in pair.items():
        for b, n in others.items():
            if b not in changed and b in alive and n >= MIN_TOGETHER and n / seen[a] >= MIN_SHARE:
                out[b] = max(out.get(b, (0, 0)), (n, seen[a]))
    return dict(sorted(out.items(), key=lambda x: -x[1][0]))


# ---- commands ----

def short(path):
    return path.replace("backend/src/main/java/tn/hydra/", "B/").replace("backend/src/test/java/tn/hydra/", "T/").replace("frontend/src/app/", "F/")


def some(paths, limit=8):
    paths = sorted(paths)
    return ", ".join(short(p) for p in paths[:limit]) + (f" … and {len(paths) - limit} more" if len(paths) > limit else "")


def changed_since(base):
    mine = set(git("diff", "--name-only", f"{base}...HEAD").splitlines())
    mine |= set(git("diff", "--name-only", "HEAD").splitlines()) | set(git("ls-files", "--others", "--exclude-standard").splitlines())
    return sorted(mine)


def also(args):
    files = tracked()
    planned = [a.replace("\\", "/") for a in args if a.replace("\\", "/") in files]
    changed = planned or changed_since(args[0] if args else "origin/main")
    print(f"# {len(changed)} file(s) {'planned' if planned else 'changed'}   (B = backend main, T = backend tests, F = frontend app)")
    for level, r, left in written(changed, links()):
        print(f"\n{level}  {r['why']}\n      → {some(left)}")
    code, tests = uses(changed, files)
    if code:
        print("\nUSES  these files use what you change:")
        for c, who in sorted(code.items()):
            print(f"      {short(c)} ← {some(who - set(changed)) or 'only files you change too'}")
    readers = table_readers(changed)
    if readers:
        print("\nUSES  you write these tables, other modules read them:")
        for t, mods in sorted(readers.items()):
            print(f"      {t} → {', '.join(sorted(mods))}")
    found = sorted({t for s in tests.values() for t in s})
    print("\nTESTS that name these files: " + (some(found, 20) or "none"))
    near = near_tests([c for c in changed if c not in tests], files) - set(found)
    if near:
        print("      no test names some of them; tests of the same folder, which may reach them through a page address: " + some(near))
    hints = together(set(changed), commits(), files)
    if hints:
        print("\nHISTORY  often changed together (a hint):")
        for f, (n, of) in list(hints.items())[:8]:
            print(f"      {short(f)}   {n} times of {of}")


def check(base):
    rules, files = links(), tracked()
    bad = [f"links.json: {p} matches no file any more ({why})" for why, p in dead_links(rules, files)]
    bad += [f"{r['why']} Change too: {', '.join(left)}" for level, r, left in written(changed_since(base), rules) if level == "MUST"]
    for b in bad:
        print("::error::" + b)
    print(f"Links: {len(rules)} rules, {len(bad)} problem(s).")
    return 1 if bad else 0


def rows(board):
    for line in board.splitlines():
        cells = [c.strip() for c in line.strip().strip("|").split(" | ")]
        if re.match(r"\| [TO]\d+\w* \|", line) and len(cells) >= 4:
            yield cells


def merged_branches():
    return set(re.findall(r"Merge pull request #\d+ from [^/\s]+/(\S+)", git("log", "origin/main", "--merges", "--format=%s", ok=False)))


def finished(row, merged):
    """A task still « in progress » whose branches are all merged: the board forgot it."""
    named = re.findall(r"`((?:feature|fix|chore|claude)/[^`]+)`", " ".join(row))
    return bool(named) and all(n in merged for n in named)


def now():
    board = (ROOT / "TASKS.md").read_text(encoding="utf-8")
    cut = lambda s, n=130: s if len(s) <= n else s[:n - 1] + "…"
    print("# HYDRA now")
    print(f"Branch: {git('branch', '--show-current').strip() or '(none)'} · not committed: {len(git('status', '--short').splitlines())} file(s)")
    print("main: " + git("log", "origin/main", "-1", "--format=%h %cs %s", ok=False).strip())
    try:
        r = subprocess.run(["gh", "pr", "list", "--state", "open", "--json", "number,title,headRefName", "--jq", '.[]|"  #\\(.number) \\(.title)  [\\(.headRefName)]"'],
                           capture_output=True, cwd=ROOT, timeout=15)
        prs = r.stdout.decode("utf-8", "replace").rstrip()
        print("\nOpen pull requests (the owner merges):\n" + (prs or "  none") if r.returncode == 0 else "\nOpen pull requests: gh is not signed in here, look on GitHub")
    except (OSError, subprocess.TimeoutExpired):
        print("\nOpen pull requests: gh is not available here, look on GitHub")
    tasks = [c for c in rows(board) if c[0].startswith("T")]
    busy = [c for c in tasks if len(c) > 3 and re.match(r"(doing|review)", c[3])]
    free = [c for c in tasks if len(c) > 3 and c[3] == "todo"]
    print("\nIn progress (do not take over another helper's task):")
    merged = merged_branches()
    print("\n".join(f"  {c[0]} [{c[2]}, {c[3]}] {cut(c[1])}" + ("\n      ! its branch is merged: correct TASKS.md" if finished(c, merged) else "")
                    for c in busy) or "  none")
    first = re.search(r"\*\*Next, in this order\*\*: (.+)", board)
    print("\nNext: " + (first.group(1) if first else "see TASKS.md"))
    print(f"\nFree tasks ({len(free)}): " + ", ".join(c[0] for c in free))
    print("Waiting for the owner:")
    print("\n".join(f"  {c[0]} {cut(c[1])}" for c in rows(board) if c[0].startswith("O") and c[2] == "todo"))
    notes = [l for l in board.split("## Handoff notes", 1)[-1].splitlines() if l.startswith("- ")][:3]
    print("\nLast handoff notes:\n" + "\n".join("  " + cut(n, 260) for n in notes))
    print("\nThen: AGENTS.md §1 · the README of the module (docs/modules/) · docs/core/WHERE-TO-CHANGE.md · hydra.py also")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    cmd, rest = (sys.argv[1] if len(sys.argv) > 1 else ""), sys.argv[2:]
    if cmd == "now":
        now()
    elif cmd == "also":
        also(rest)
    elif cmd == "check":
        sys.exit(check(rest[0] if rest else "origin/main"))
    else:
        print(__doc__)
        sys.exit(1)
