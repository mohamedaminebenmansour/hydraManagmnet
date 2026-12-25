"""T187 (docs/modules/platform/vitesse.md, VI-7): each PrimeNG piece that a screen draws has its colours in theme-parts.ts, and a page outside the frame asks for them.

Without its line the piece is drawn without colours: nothing breaks, nothing is red, the page is only ugly. Needs `npm ci` first: the pieces inside a piece are read there.
"""
import posixpath
import re
import sys
from pathlib import Path

FRONT = Path(__file__).resolve().parents[2] / 'frontend'
USED = re.compile(r"""from\s+['"]primeng/([a-z]+)['"]""")


def inside(name, read):
    """The piece and the pieces it draws itself: `read(name)` gives its code."""
    seen, left = set(), [name]
    while left:
        n = left.pop()
        if n not in seen:
            seen.add(n)
            left += USED.findall(read(n))
    return seen


def missing(sources, parts, read, themed):
    """{piece: file that uses it} for the pieces that have colours in the theme and no line in theme-parts.ts."""
    have = set(re.findall(r"@primeuix/themes/aura/([a-z]+)'", parts))
    out = {}
    for path, text in sources.items():
        for used in USED.findall(text):
            for n in inside(used, read):
                if n != 'base' and themed(n) and n not in have:
                    out.setdefault(n, path)
    return out


def undressed(routes, draws):
    """The pages of app.routes.ts opened without `drawn(...)` that draw a piece. The pages of app.pages.ts are inside the frame, which has it."""
    return [p for p in re.findall(r"loadComponent: \(\) => import\('([^']+)'\)", routes) if draws(p)]


def draws(start, sources):
    """Does this file, or a file it imports, use a PrimeNG piece?"""
    seen, left = set(), [start]
    while left:
        path = left.pop()
        if path in seen or path not in sources:
            continue
        seen.add(path)
        if USED.search(sources[path]):
            return True
        left += [posixpath.normpath(posixpath.join(posixpath.dirname(path), i)) + '.ts' for i in re.findall(r"""from\s+['"](\.[^'"]+)['"]""", sources[path])]
    return False


def main():
    app = FRONT / 'src/app'
    if not (FRONT / 'node_modules/primeng').is_dir():
        print('speed: run `npm ci` in frontend first')
        return 0

    def read(name):
        f = FRONT / f'node_modules/primeng/fesm2022/primeng-{name}.mjs'
        return f.read_text(encoding='utf-8') if f.exists() else ''

    sources = {str(f.relative_to(FRONT)): f.read_text(encoding='utf-8') for f in app.rglob('*.ts') if not f.name.endswith('.spec.ts')}
    parts = (app / 'core/theme-parts.ts').read_text(encoding='utf-8')
    wrong = [f"{path}: primeng/{n} has no line in core/theme-parts.ts: it would be drawn without colours" for n, path in
             sorted(missing(sources, parts, read, lambda n: (FRONT / f'node_modules/@primeuix/themes/dist/aura/{n}').is_dir()).items())]
    wrong += [f"src/app/app.routes.ts: {page} is opened without drawn(...)" for page in undressed(sources['src/app/app.routes.ts'], lambda p: draws(posixpath.normpath('src/app/' + p) + '.ts', sources))]
    for w in wrong:
        print('::error::' + w)
    print('speed: ' + (f'{len(wrong)} to correct' if wrong else 'ok'))
    return 1 if wrong else 0


if __name__ == '__main__':
    sys.exit(main())
