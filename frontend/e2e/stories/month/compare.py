"""T199: the totals of HYDRA beside those of tools/controle/analyse.py, to the millime.
Usage: python3 compare.py <folder of the story>      reads argent-du-bureau.json and hydra-totaux.json, written by 199-invented-month.mjs
It reads donnees.zip too, the folder the gérante took away (T201): its operations, added up by hand, must give the same balances (T202).
It makes the Excel, reads it with convert.py, analyses it with analyse.py, then compares every account, every chantier and every subcontractor."""
import io
import json
import os
import subprocess
import sys
import zipfile

import openpyxl

OUT = sys.argv[1]
HERE = os.path.dirname(os.path.abspath(__file__))
TOOLS = os.path.join(HERE, '../../../../tools/controle')
NAMES = os.path.join(HERE, 'noms.json')
at = lambda name: os.path.join(OUT, name)


def run(*args):
    done = subprocess.run([sys.executable, *args], capture_output=True, text=True)
    if done.returncode: sys.exit(done.stdout + done.stderr)
    return done.stdout


run(os.path.join(HERE, 'excel.py'), at('argent-du-bureau.json'), at('novembre.xlsx'))
run(os.path.join(TOOLS, 'convert.py'), at('novembre.xlsx'), at('data.json'), NAMES)
run(os.path.join(TOOLS, 'analyse.py'), at('data.json'), at('novembre.xlsx'), at('analyse.xlsx'), NAMES)
hydra = json.load(open(at('hydra-totaux.json'), encoding='utf-8'))
wb = openpyxl.load_workbook(at('analyse.xlsx'), data_only=True)


def rows(sheet):
    """Every line of a sheet by the titles of its columns, wherever its first line is."""
    lines = list(wb[sheet].iter_rows(values_only=True))
    top = next(i for i, l in enumerate(lines) if sum(isinstance(v, str) for v in l) >= 4)
    return [dict(zip(lines[top], l)) for l in lines[top + 1:] if any(v is not None for v in l)]


bad = 0


def same(what, ours, excel):
    global bad
    ok = round(float(ours) * 1000) == round(float(excel) * 1000)
    bad += not ok
    print('OK   ' if ok else 'FAULT', f'{what:<46} HYDRA {float(ours):>12.3f}   analyse.py {float(excel):>12.3f}')


accounts = {r['Compte / caisse']: r for r in rows('Comptes')}
for name, h in hydra['accounts'].items():
    r = accounts[name]
    same(f'{name}: in', h['in'], r['Entrées'] + r['Transferts reçus'])
    same(f'{name}: out', h['out'], r['Sorties'] + r['Transferts envoyés'])
    same(f'{name}: balance', h['end'], r['Solde calculé'])
projects = {r['Projet']: r for r in rows('Projets') if r['Compte / caisse'] == 'TOTAL PROJET'}
for name, h in hydra['projects'].items():
    same(f'{name}: spent', h['out'], projects[name]['Sorties (dépenses)'])
    same(f'{name}: received', h['in'], projects[name]['Entrées'])
subs = {r['Feuille Excel']: r for r in rows('Sous-traitants 90-10')}
for name, h in hydra['subs'].items():
    r = subs[name]
    same(f'{name}: work, 10 % kept', h['work'], r['Total crédit (travaux)'])
    same(f'{name}: paid', h['paid'], r['Payé'])
    same(f'{name}: left', h['left'], r['Solde (crédit − payé)'])
zip_ = at('donnees.zip')
if os.path.exists(zip_):
    book = openpyxl.load_workbook(io.BytesIO(zipfile.ZipFile(zip_).read('4 Argent.xlsx')), read_only=True)
    lines = book['Opérations'].iter_rows(values_only=True)
    head, left = next(lines), {name.replace('Caisse chantier', 'Caisse'): 0 for name in accounts if name in hydra['accounts']}
    for r in (dict(zip(head, l)) for l in lines):
        if r['Statut'] != 'Comptabilisé': continue
        if r['Vers'] in left: left[r['Vers']] += round((r['Montant'] if r['Montant reçu'] is None else r['Montant reçu']) * 1000)   # an envelope counts for what arrived
        if r['De'] in left: left[r['De']] -= round(r['Montant'] * 1000)
    for name, balance in left.items():
        same(f'{name}: balance in the data taken away', balance / 1000, accounts[name.replace('Caisse', 'Caisse chantier')]['Solde calculé'])
print(f'\n{bad} difference(s)')
sys.exit(1 if bad else 0)
