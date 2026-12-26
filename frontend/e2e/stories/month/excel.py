"""T199: the Excel of the office for the invented month, in the layout of « Caisse des projets » (tools/controle/convert.py reads it).
Usage: python3 excel.py argent-du-bureau.json novembre.xlsx
The figures are those of the papers of the story; none of them is read in HYDRA."""
import datetime as dt
import json
import sys

import openpyxl

money = json.load(open(sys.argv[1], encoding='utf-8'))
wb = openpyxl.Workbook()
day = dt.date.fromisoformat


def order(rows): return sorted(rows, key=lambda x: x['date'])


# « Caisse Central »: the bank. Columns: 3 date, 4 bon, 5 invoice, 6 who, 7 project, 8 label, 9 mode, 10 account, 11 in, 12 out, 14 note; data from row 4.
ws = wb.active
ws.title = 'Caisse Central'
ws.cell(1, 3, 'CAISSE CENTRAL')
for c, title in enumerate(['Date', 'Bon', 'Fct', 'Sous-traitant', 'Destination', 'Désignation', 'Mode', 'Compte', 'Crédit', 'Débit', 'Solde', 'Observation'], 3): ws.cell(3, c, title)
for r, x in enumerate(order(money['bank']), 4):
    for c, v in {3: day(x['date']), 4: x['bon'], 5: x['facture'], 6: x['cat'], 7: x.get('dest', ''), 8: x['what'], 9: x['mode'], 10: 'Banque 1', 11: x['in'] or None, 12: x['out'] or None}.items(): ws.cell(r, c, v)

BOX = ['Date', 'Désignation', 'Mode', 'Crédit', 'Débit', 'Destination', 'Bon', 'Facture', 'Observation']
for site, rows in money['boxes'].items():
    ws = wb.create_sheet(f'Caisse Chantier {site}')
    ws.append(BOX)
    for x in order(rows): ws.append([day(x['date']), x['what'], x['mode'], x['in'] or None, x['out'] or None, x.get('dest', ''), x['bon'], x['facture'], None])
for site in money['boxes']: wb.create_sheet(f'STE SOC-B {site}').append(BOX)                      # no partner this month: the sheet is there, empty

for name, rows in money['sub'].items():
    ws = wb.create_sheet(name)
    ws.append(['Date', 'Désignation', 'Mode', 'Crédit', 'Débit'])
    for x in order(rows): ws.append([day(x['date']), x['what'], x['mode'], x['work'] or None, x['paid'] or None])
wb.save(sys.argv[2])
print(sys.argv[2], len(money['bank']) + sum(map(len, money['boxes'].values())), 'lines')
