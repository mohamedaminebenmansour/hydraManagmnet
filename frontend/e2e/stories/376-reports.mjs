/**
 * T376, T377 (docs/modules/field/rapport-du-mois.md): a day of the chantier becomes a paper for the client, without typing. Invented people and things only.
 *   node e2e/stories/376-reports.mjs   (settings: top of lib.mjs; SHOTS=no takes no picture; PHOTO=<file.jpg> to use your own picture). It ends with 1 when something is not as written.
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Person, Phone, Table, company, done, id, must, print, sql, today } from './lib.mjs';

const t = new Table('376-rapports'), SHOTS = process.env.SHOTS !== 'no', SIZES = [390, 1440];
const co = company('SOC-A'), { people } = co, line = id(), site = co.siteA;
const boss = await Person.signIn(people.gerant), checker = await Person.signIn(people.conducteur), chief = await Phone.signIn(people.chefChantier);
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const picture = async color => {
  if (process.env.PHOTO) return readFileSync(process.env.PHOTO);
  const p = await boss.context.newPage();
  await p.setContent(`<body style="margin:0;background:${color}"><div style="margin:120px 0;height:90px;background:#4b6a88"></div>`);
  const b = await p.screenshot({ type: 'jpeg', quality: 60, clip: { x: 0, y: 0, width: 640, height: 360 } });
  await p.close();
  return b;
};
const article = (no, name, unit, quantity) => {
  const version = sql(`select id from bordereau_version where project_id = '${site}' and status = 'ACTIVE' limit 1`) || sql(`insert into bordereau_version (org_id, project_id, version_no, label, status) values ('${co.org}', '${site}', 1, 'Initial', 'ACTIVE') returning id`).split('\n')[0];
  return sql(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', '${no}', 900 + ${quantity}, '${name}', '${unit}', ${quantity}, 10) returning article_id`).split('\n')[0];
};
sql(`insert into project_member (project_id, user_id, can_upload) values ('${site}', '${people.chefChantier.id}', true) on conflict (project_id, user_id) do update set can_upload = true`);
must(await boss.put('/api/places/lines', { id: line, projectId: site, name: 'Conduite 1', text: 'R1;0;36,8000;10,1800\nR2;100;36,8009;10,1800\nR3;200;36,8018;10,1800', version: null }), 'line');
const dig = article('3.1', 'Fouille en tranchée', 'ml', 900), lay = article('3.2', 'Pose PEHD DE 160', 'ml', 800);

const said = (articleId, quantity, step, from, to) => ({ id: id(), projectId: site, kind: 'WORK', capturedAt: new Date(Date.now() - 60_000).toISOString(), articleId, quantity, uom: 'ml', files: 1, place: { lineId: line, step, fromPk: from, toPk: to, pictured: true } });
const all = [said(dig, 60, 'Tranchée', 0, 60), said(lay, 45, 'Pose', 0, 45), said(lay, 12, 'Pose', 45, 57)];
must(await chief.send(...all), 'send');
for (const [i, e] of all.entries()) { const p = await picture(['#a9845b', '#8f9e6b', '#c2a878'][i]); must(await chief.file(e.id, { buffer: p }, id(), print(p), 'PHOTO'), 'photo'); }
for (const e of all.slice(0, 2)) must(await checker.post(`/api/field-entries/${e.id}/accept`, { work: { articleKey: e.articleId, quantity: e.quantity, uom: 'ml', by: 'OURS' } }), 'accept');

// ── The day (T376) ─────────────────────────────────────────────────────────────────────────
const day = `/rapport/${site}/${today()}`;
await checker.go(`/fiches/${site}/${today()}`);
await checker.page.getByRole('link', { name: 'Rapport du jour' }).click();
await checker.see('Travaux faits');
let page = await checker.text();
good('Conducteur', '« Rapport du jour »: what was accepted, with its number and its place', page.match(/Fouille en tranchée[^\n]*/)?.[0], page.includes('60 ml') && page.includes('3.1') && page.includes('Conduite 1 : de R1'));
odd('Conducteur', '12 ml are not checked: apart, never in a total', page.match(/À vérifier[^\n]*/)?.[0], page.includes('À vérifier, pas compté') && page.includes('12 ml') && !page.includes('57 ml'));
if (SHOTS) await checker.shot('376-jour', SIZES);
const file = async (kind, period, name) => {
  const r = await checker.context.request.get(`/api/site-days/report/${kind}?projectId=${site}&period=${period}`), b = await r.body();
  writeFileSync(join(OUT, name), b);
  return { ok: r.status() === 200, head: b.subarray(0, 4).toString('latin1'), size: b.length };
};
const pdf = await file('pdf', today(), '376-jour.pdf'), xls = await file('excel', today(), '376-jour.xlsx');
good('Conducteur', 'the PDF with the photos, and the Excel', `${pdf.size} and ${xls.size} bytes`, pdf.ok && pdf.head === '%PDF' && xls.ok && xls.head.startsWith('PK'));

// ── The week, the month and the columns of the company (T377) ──────────────────────────────
const before = today(-1), machine = sql(`insert into site_resource (org_id, kind, name, created_by) values ('${co.org}', 'MACHINE', 'Pelle 1', '${people.gerant.id}') returning id`).split('\n')[0];
const worker = sql(`insert into site_resource (org_id, kind, name, created_by) values ('${co.org}', 'PEOPLE', 'Manœuvre', '${people.gerant.id}') returning id`).split('\n')[0];
const rain = sql(`insert into site_condition (org_id, family, label) values ('${co.org}', 'WEATHER', 'Pluie forte') returning id`).split('\n')[0];
for (const [d, stopped] of [[before, true], [today(), false]]) {
  const sheet = sql(`insert into site_day (id, org_id, project_id, day, created_by) values (gen_random_uuid(), '${co.org}', '${site}', '${d}', '${people.chefChantier.id}') returning id`).split('\n')[0];
  sql(`insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, idle_reason) values ('${co.org}', '${sheet}', 1, '${worker}', 4, 8, null), ('${co.org}', '${sheet}', 2, '${machine}', 1, ${stopped ? "0, 'BREAKDOWN'" : '6, null'})`);
  if (stopped) sql(`insert into site_day_condition (day_id, condition_id, org_id) values ('${sheet}', '${rain}', '${co.org}')`);
}
await boss.go(`/rapport/${site}/semaine-${before}`);
await boss.see('Jour par jour');
page = await boss.text();
odd('Gérante', 'a day of rain with the machine broken is said, not hidden', page.match(/Pelle 1[^\n]*/)?.[0], page.includes('Pluie forte') && page.includes('Pelle 1 : en panne'));
if (SHOTS) await boss.shot('377-semaine', SIZES, 'text=Jour par jour');
await boss.press('Colonnes');
await boss.page.getByLabel('Votre mot pour Fait').fill('Quantité faite');
for (let i = 0; i < 4; i++) await boss.page.getByRole('button', { name: 'Monter Fait' }).click();
if (SHOTS) await boss.shot('377-colonnes', SIZES);
await boss.press('Enregistrer');
await boss.page.getByRole('columnheader', { name: 'Quantité faite' }).waitFor();
const heads = await boss.page.locator('thead th').allInnerTexts();
good('Gérante', 'puts the columns in the order of the file of the company', heads.join(' | '), heads[1] === 'Quantité faite');
const month = today().slice(0, 7), number = async p => (await boss.get(`/api/site-days/report?projectId=${site}&period=${p}`)).json;
const first = await number(today()), whole = await number(month);
good('Gérante', 'the month says the same as its days', `${whole.works.map(w => w.month)} = ${first.works.map(w => w.month)}`, JSON.stringify(whole.works.map(w => w.month)) === JSON.stringify(first.works.map(w => w.month)));
await file('pdf', `semaine-${before}`, '377-semaine.pdf');
const book = await file('excel', month, '377-mois.xlsx');
good('Gérante', 'the month in Excel', `${book.size} bytes`, book.ok);
odd('Conducteur', 'may not change the columns of everybody', '403', (await checker.put('/api/site-days/report/columns', [{ key: 'ARTICLE' }, { key: 'DONE' }])).status === 403);

const bad = t.end(boss, checker);
await done();
process.exit(bad ? 1 : 0);
