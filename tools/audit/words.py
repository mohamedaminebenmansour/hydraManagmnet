"""T222: the French words of the journal are written once, in audit-words.ts. This copies them for the server, which writes the Excel.
Run after a new word: python tools/audit/words.py   (JournalTest says when the copy is old)."""
import pathlib, re

ROOT = pathlib.Path(__file__).resolve().parents[2]
TS = (ROOT / 'frontend/src/app/features/audit/audit-words.ts').read_text(encoding='utf-8')
TEXT = r"('(?:\\.|[^'\\])*'|\"(?:\\.|[^\"\\])*\")"


def part(name):
    start = TS.index('const ' + name + ':')
    return TS[start:TS.index('\n};', start)]


def words(name, before=''):
    return [(k, re.sub(r'\\(.)', r'\1', v[1:-1])) for k, v in re.findall(r'(\w+): ' + before + TEXT, part(name))]


lines = ['A ' + k + ' = ' + v for k, v in words('ACTIONS')]
lines += ['E ' + k + ' = ' + v for k, v in words('ENTITIES', r"\{ icon: '[^']*', label: ")]
lines += ['F ' + k + ' = ' + v for k, v in words('FACTS')]
(ROOT / 'backend/src/main/resources/audit/words.txt').write_text('\n'.join(lines) + '\n', encoding='utf-8', newline='\n')
print(len(lines), 'words')
