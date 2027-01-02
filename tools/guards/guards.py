#!/usr/bin/env python3
"""Guards of « easy to change » (T47, docs/core/EASY-TO-CHANGE.md). Read-only: it only reads the repository.

Usage (from the repo root):
  python tools/guards/guards.py [base]     # base = the branch to compare with, default origin/main

There is no list of exceptions: what exists on the base branch is accepted, nothing new is added. Refused:
  1. two modules that start to use each other in both directions (BE-01);
  2. one more controller that reads the database itself (BE-03);
  3. more PrimeNG pieces used directly in the screens, when HYDRA has its own;
  4. more fixed sizes (text, spaces, corners) in the screens, when _tokens.scss has them;
  5. a second place for corner messages: each one draws every message again (T138);
  6. PrimeNG after 21, PrimeIcons after 7, its themes after 2: they are no longer free (T138, D261);
  7. a button that shows only a sign and has no name: a screen reader says « button », and nobody can learn it (T138);
  8. one more plain box for a number with decimals: `type="number"` turned 2.5 into 5. HYDRA has hydra-number-input and hydra-money-input (T312);
  9. more grey buttons that do not say why: `why` on hydra-button (T356). Busy and next/previous page buttons are not counted;
 10. a circle or a « Chargement… » made by hand in a page: hydra-loading is the one way to wait (T357);
 11. {{ 'rien n\\'est' }} with one sign \\ in a template of a .ts file: the page shows the code itself to the person (T460). Two signs are needed.
"""
import json
import re
import subprocess
import sys

BACK = "backend/src/main/java/tn/hydra/"
SCREENS = "frontend/src/app/features/"
# Only pieces with a replacement. A new one is added here when HYDRA has its own. « dialog » waits for the owner: hydra-panel kind="window" replaces it, but a test says it is not counted.
OWN = {"button": "hydra-button", "tag": "hydra-status", "select": "hydra-pick", "inputnumber": "hydra-money-input ou hydra-number-input",
       "datepicker": "hydra-date-input", "inputtext": "<input class=\"hy-input\"> dans hydra-field",
       "confirmdialog": "AskService", "drawer": "hydra-panel"}
PIECE = re.compile(r"""from ['"]primeng/(%s)['"]""" % "|".join(OWN))
SIZE = re.compile(r"(?<![\w-])(?:font-size|padding|margin|gap|border-radius)(?:-(?:top|right|bottom|left))?\s*:([^;}\"'`]*)")
# 1 to 3 px are lines, 999 px is a round end: no token for them.
NUMBER = re.compile(r"(?<![\w.-])(?!999px)(?:[4-9]|\d{2,})(?:\.\d+)?px")


# A tag, its attributes (a « > » inside quotes is not its end), and for a button what is inside.
SIGN_BUTTON = re.compile(r"""<(button|p-button)\b((?:"[^"]*"|'[^']*'|[^>"'])*)>(?:(.*?)</\1>)?""", re.S)
NAMED = re.compile(r"aria-?label|(?:^|[\s\[])label\]?\s*=", re.I)

# A box of a template. A whole number (days, hours) says inputmode="numeric" and stays a plain box.
BOX = re.compile(r"""<input\b((?:"[^"]*"|'[^']*'|[^>"'])*)>""", re.S)
DECIMAL = re.compile(r"""inputmode\]?=["']+decimal|type\]?=["']+number""")

HYDRA_BUTTON = re.compile(r"""<hydra-button\b((?:"[^"]*"|'[^']*'|[^>"'])*)>""", re.S)
GREY = re.compile(r"""\[disabled\]="([^"]*)\"""")
# At work, or at the first or last page: the button says it by itself.
PLAIN_GREY = re.compile(r"!?\w*(?:busy|acting|saving|sending|loading|uploading|posting|linking|trying|opening)\w*\(\)(?: [!=]== [^&|]+)?|.*\b[pP]age\b.*|.*>= (?:now|max)|.*<= min|\$first|\$last|i === .*|true|.*\b(?:p\.)?month(?:\(\))? ?[<>]=? ?.*", re.S)

LAST_FREE = {"primeng": 21, "primeicons": 7, "@primeuix/themes": 2}
TOAST_HOME = "frontend/src/app/shared/ui/corner.component.ts"


def git(*args, ok=(0,)):
    r = subprocess.run(["git", "-c", "core.quotepath=off", *args], capture_output=True)
    if r.returncode not in ok:
        sys.exit("git " + " ".join(args) + "\n" + r.stderr.decode("utf-8", "replace"))
    return r.stdout.decode("utf-8", "replace")


def lines(rev, pattern, root):
    for line in git("grep", "-I", "-E", pattern, rev, "--", root, ok=(0, 1)).splitlines():
        path, _, text = line[len(rev) + 1:].partition(":")
        yield path, text


def files_with(rev, pattern, root="frontend/src/app/"):
    found = git("grep", "-l", "-I", "-E", pattern, rev, "--", root, ok=(0, 1)).splitlines()
    return [p for p in (line[len(rev) + 1:] for line in found) if not p.endswith(".spec.ts")]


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


def nameless(text):
    """How many buttons of a template show only a sign and have no name. A line « ng-container » can bring words: not counted."""
    n = 0
    for tag, attributes, inside in SIGN_BUTTON.findall(text):
        words = re.sub(r"@(?:if|else|for)[^{]*\{|(?<!\})\}(?!\})|<[^>]*>|[×✕\s]", "", inside) if tag == "button" else ""
        n += not (NAMED.search(attributes) or words or "ng-container" in inside or "<img" in inside)
    return n


def raw_numbers(text):
    """How many plain boxes of a template take a number that may have decimals."""
    return sum(bool(DECIMAL.search(a)) and 'inputmode="numeric"' not in a for a in BOX.findall(text))


HAND_WAIT = re.compile(r"<[a-z][^<>]*>[^<>{]*(<i[^>]*></i> *)?Chargement[^<{]*…|'Chargement[^']*…' *}}|pi-spin ")


# In a .ts file the template is a text between backquotes: one \ disappears, the word is cut and Angular prints the code.
SHOWN_CODE = re.compile(r"""\{\{(?:(?!\}\}).)*?(?<!\\)\\['"](?:(?!\}\}).)*\}\}""")


def silent_grey(text):
    """How many hydra-button of a template can be grey without a word that says why."""
    n = 0
    for a in HYDRA_BUTTON.findall(text):
        grey = GREY.search(a)
        n += bool(grey) and not re.search(r"""[\s\["]why\]?=""", a) and not PLAIN_GREY.fullmatch(grey.group(1).strip())
    return n


def not_free(package_json):
    """{package: version asked} for the packages of LAST_FREE that go past their last free major version."""
    asked = json.loads(package_json)
    asked = {**asked.get("dependencies", {}), **asked.get("devDependencies", {})}
    # Anything that is not a plain number (« latest », « >=7 », a tag) could bring the paid one.
    plain = {k: re.fullmatch(r"[~^]?(\d+)\.\d+\.\d+", asked[k]) for k in LAST_FREE if k in asked}
    return {k: asked[k] for k, m in plain.items() if not m or int(m.group(1)) > LAST_FREE[k]}


def measure(rev):
    return {"pairs": both_ways(module_links(lines(rev, r"tn\.hydra\.[a-z]+\.", BACK))),
            "sql": {p for p, _ in lines(rev, r"\b(JdbcTemplate|EntityManager|[A-Z][A-Za-z]*Repository)\b", BACK) if p.endswith("Controller.java")},
            "pieces": total(lines(rev, "primeng/", SCREENS), lambda t: len(PIECE.findall(t))),
            "sizes": total(lines(rev, "[0-9]px", SCREENS), sizes),
            "toasts": {p for p, t in lines(rev, "<p-toast[ />]", "frontend/src/app/") if not p.endswith(".spec.ts") and not t.lstrip().startswith("*")},
            "nameless": {p: n for p in files_with(rev, "<(p-)?button") if (n := nameless(git("show", rev + ":" + p)))},
            "numbers": {p: n for p in files_with(rev, "<input", SCREENS) if (n := raw_numbers(git("show", rev + ":" + p)))},
            "grey": {p: n for p in files_with(rev, "<hydra-button", SCREENS) if (n := silent_grey(git("show", rev + ":" + p)))},
            "waits": total(lines(rev, "Chargement|pi-spin ", SCREENS), lambda t: len(HAND_WAIT.findall(t))),
            "shown": total(((p, t) for p, t in lines(rev, r"\{\{.*\\['\"]", "frontend/src/app/") if p.endswith(".ts")), lambda t: len(SHOWN_CODE.findall(t))),
            "paid": not_free(git("show", rev + ":frontend/package.json"))}


def judge(before, now):
    """French messages; an empty list = nothing to say."""
    out = [f"Les modules « {a} » et « {b} » s'utilisent maintenant dans les deux sens : l'un ne peut plus changer sans l'autre. "
           "Gardez un seul sens : un événement (DomainEventService) ou une interface dans le module du bas (BE-01)."
           for a, b in sorted(now["pairs"] - before["pairs"])]
    out += [f"{p} lit la base lui-même : mettez la requête dans une classe …Query ou …Service (BE-03)." for p in sorted(now["sql"] - before["sql"])]
    out += [f"{p} contient une deuxième place pour les messages : chaque message serait dessiné deux fois. Il n'y en a qu'une, dans {TOAST_HOME}."
            for p in sorted(now["toasts"] - {TOAST_HOME})]
    out += [f"{k} {v} n'est plus gratuit. Gardez la version {LAST_FREE[k]}, écrite avec des chiffres (D261)." for k, v in sorted(now["paid"].items())]
    out += [f"{p} : {n} bouton(s) avec un signe et sans nom. Écrivez aria-label=\"ce que fait le bouton\"." for p, n in sorted(now["nameless"].items())
            if n > before["nameless"].get(p, 0)]
    out += [f"{p} : une case simple pour un nombre à virgule. Quantité, taux : <hydra-number-input> ; montant : <hydra-money-input>. Nombre entier : inputmode=\"numeric\" (T312)."
            for p, n in sorted(now.get("numbers", {}).items()) if n > before.get("numbers", {}).get(p, 0)]
    out += [f"{p} : {n} phrase(s) où la page montrerait le code. Dans un .ts, écrivez deux signes \\\\ devant l'apostrophe (T460)."
            for p, n in sorted(now.get("shown", {}).items())]
    for key, words in (("pieces", "pièces PrimeNG utilisées directement dans les écrans. Utilisez celles de shared/ui et shared/forms : "
                                  + ", ".join(f"{k} → {v}" for k, v in OWN.items())),
                       ("sizes", "tailles fixes (texte, espaces, coins) dans les écrans. Utilisez les variables de frontend/src/styles/_tokens.scss"),
                       ("grey", "boutons gris qui ne disent pas pourquoi. Écrivez ce qu'il faut faire : why=\"Écrivez le motif.\" sur hydra-button (T356)"),
                       ("waits", "attentes faites à la main. Utilisez <hydra-loading /> : liste, shape=\"page\" ou shape=\"small\" (T357)")):
        before.setdefault(key, {}), now.setdefault(key, {})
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
                       ("pieces", "Pièces PrimeNG remplaçables dans les écrans"), ("sizes", "Tailles fixes dans les écrans"),
                       ("nameless", "Boutons avec un signe et sans nom"), ("numbers", "Cases simples pour un nombre à virgule"),
                       ("grey", "Boutons gris sans raison"), ("waits", "Attentes faites à la main")):
        a, b = (sum(m[key].values()) if isinstance(m[key], dict) else len(m[key]) for m in (before, now))
        print(f"{words} : {b}, {a} avant.")
    problems = judge(before, now)
    for p in problems:
        print("::error title=Facile à changer::" + p)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
