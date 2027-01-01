"""The server tests in parts that run at the same time (T407). Used by .github/workflows/ci.yml.

  python tools/checks/parts.py list 1 4                 the classes of part 1 of 4, one a line: a file for `-Dsurefire.includesFile`
  python tools/checks/parts.py check <reports folder>   after all the parts: every class with a test has a report and ran one; else it is red
  python tools/checks/parts.py times <reports folder>   writes tools/checks/test-times.txt again, from real reports

Each class goes to the part that has the least to do, the slowest first. A new class has no time yet: it counts as an ordinary one and is never left out.
The times only share the work: a wrong time makes the checks slower, it never hides a test.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TESTS = ROOT / "backend/src/test/java"
TIMES = Path(__file__).with_name("test-times.txt")
USUAL = 6.0                                                    # seconds of a class that nobody measured
A_TEST = re.compile(r"^\s*@(?:[\w.]*\.)?(?:Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b", re.M)
EXTENDS = re.compile(r"\bclass\s+(\w+)(?:<[^{]*?>)?\s+extends\s+(\w+)")
ABSTRACT = re.compile(r"^(?:public\s+)?abstract\s+class\s", re.M)


def classes(folder=TESTS):
    """Every class that holds a test, its own or one of its parent: « tn.hydra.place.PlaceTest »."""
    text = {p: p.read_text(encoding="utf-8") for p in sorted(Path(folder).rglob("*.java"))}
    has = {p.stem for p, t in text.items() if A_TEST.search(t)}
    parent = {m[1]: m[2] for t in text.values() for m in EXTENDS.finditer(t)}

    def tested(name):
        seen = set()
        while name and name not in seen:
            if name in has:
                return True
            seen.add(name)
            name = parent.get(name)
        return False
    return [".".join(p.relative_to(folder).with_suffix("").parts) for p, t in text.items() if tested(p.stem) and not ABSTRACT.search(t)]


def times(file=TIMES):
    if not Path(file).exists():
        return {}
    return {n: float(s) for n, s in (line.split() for line in Path(file).read_text(encoding="utf-8").splitlines() if line and not line.startswith("#"))}


def share(names, known, parts):
    """The slowest first, each to the part with the least to do. The same answer on every computer."""
    out, load = [[] for _ in range(parts)], [0.0] * parts
    for name in sorted(names, key=lambda n: (-known.get(n, USUAL), n)):
        i = load.index(min(load))
        out[i].append(name)
        load[i] += known.get(name, USUAL)
    return [sorted(p) for p in out]


def reports(folder):
    """What really ran: class -> (tests, skipped, seconds). Nested classes count for the class that holds them."""
    out = {}
    for f in Path(folder).rglob("TEST-*.xml"):
        suite = ET.parse(f).getroot()
        name = suite.get("name").split("$")[0]
        ran, skipped, seconds = out.get(name, (0, 0, 0.0))
        out[name] = (ran + int(suite.get("tests")), skipped + int(suite.get("skipped")), seconds + float(suite.get("time").replace(",", "")))
    return out


def missing(names, ran):
    return [n for n in names if ran.get(n, (0,))[0] == 0]


def main(args):
    if args[0] == "list":
        part, parts = int(args[1]), int(args[2])
        if not 1 <= part <= parts:
            sys.exit(f"Part {part} of {parts} does not exist.")
        print("\n".join(n.replace(".", "/") + ".java" for n in share(classes(), times(), parts)[part - 1]))
    elif args[0] == "check":
        names, ran = classes(), reports(args[1])
        left = missing(names, ran)
        print(f"{len(names)} classes with tests in the code, {len(ran)} with a report, {sum(r[0] for r in ran.values())} tests run, {sum(r[1] for r in ran.values())} skipped.")
        if left:
            print("::error::These test classes ran no test: " + ", ".join(left))
            sys.exit(1)
    elif args[0] == "times":
        ran = reports(args[1])
        TIMES.write_text("# Seconds of each class of server tests (T407). Written by `python tools/checks/parts.py times <reports>`: it only shares the work between the parts.\n"
                         + "".join(f"{n} {ran[n][2]:.1f}\n" for n in sorted(ran)), encoding="utf-8", newline="\n")
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:] or [""])
