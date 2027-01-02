"""T201: opens the ZIP a company took away and says what is inside, as JSON: the lines of each sheet, the files, and which of the given words are found anywhere.
python3 takeout-check.py data.zip word word…"""
import io, json, sys, warnings, zipfile
from openpyxl import load_workbook

warnings.simplefilter('ignore')
z = zipfile.ZipFile(sys.argv[1])
bad = z.testzip()
words, found, sheets = sys.argv[2:], set(), {}
for name in z.namelist():
    if not name.endswith('.xlsx') or name.startswith('fichiers/documents/'):          # a paper that a person deposited: not a book of HYDRA
        continue
    for ws in load_workbook(io.BytesIO(z.read(name)), read_only=True):
        n = -1
        for row in ws.iter_rows(values_only=True):
            n += 1
            line = '|'.join('' if v is None else str(v) for v in row)
            found.update(w for w in words if w in line)
        sheets[f'{name} > {ws.title}'] = n
print(json.dumps({'broken': bad, 'sheets': sheets, 'files': [n for n in z.namelist() if n.startswith('fichiers/') and n != 'fichiers/liste.xlsx'],
                  'found': sorted(found), 'readMe': z.read('LISEZ-MOI.txt').decode('utf-8-sig')}, ensure_ascii=False))
