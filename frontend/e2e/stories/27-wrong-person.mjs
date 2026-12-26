/** T188, road step 27: the wrong person, in the real application. `node e2e/stories/27-wrong-person.mjs` */
import { createRequire } from 'node:module';
import { deflateRawSync } from 'node:zlib';
import { Person, Table, URL_, company, done, id, must, sql, today } from './lib.mjs';

const t = new Table('27-la-mauvaise-personne');
const co = company(), other = company('SOC-Z Concurrent');
const P = {};
for (const k of ['gerant', 'chefProjet', 'chefChantier', 'finance', 'achat', 'magasin', 'bureau', 'autreChantier']) P[k] = await Person.signIn(co.people[k]);
const { gerant, chefProjet, chefChantier, finance, achat, magasin, bureau, autreChantier } = P;
const stranger = await Person.signIn(other.people.gerant);
const count = q => sql(`select count(*) from ${q}`);

/** An .xlsx made by hand: one sheet, these rows as XML. A true zip, so that the server opens it as it opens the file of a person. */
function excel(rows) {
  const part = (name, text) => {
    const data = Buffer.from(text), body = deflateRawSync(data, { level: 9 }), n = Buffer.from(name);
    return { n, data, body, crc: crc(data) };
  };
  const head = '<?xml version="1.0" encoding="UTF-8"?>';
  const parts = [
    part('[Content_Types].xml', head + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>'),
    part('_rels/.rels', head + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>'),
    part('xl/workbook.xml', head + '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Liste" sheetId="1" r:id="rId1"/></sheets></workbook>'),
    part('xl/_rels/workbook.xml.rels', head + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>'),
    part('xl/worksheets/sheet1.xml', head + `<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>${rows}</sheetData></worksheet>`),
  ];
  const out = [], central = [];
  let at = 0;
  for (const p of parts) {
    const f = Buffer.alloc(26);
    f.writeUInt16LE(20, 0); f.writeUInt16LE(8, 4); f.writeUInt32LE(p.crc, 10); f.writeUInt32LE(p.body.length, 14); f.writeUInt32LE(p.data.length, 18); f.writeUInt16LE(p.n.length, 22);
    out.push(Buffer.from('PK\x03\x04', 'latin1'), f, p.n, p.body);
    const tail = Buffer.alloc(12);
    tail.writeUInt32LE(at, 8);
    central.push(Buffer.from('PK\x01\x02', 'latin1'), Buffer.from([20, 0]), f, tail.subarray(0, 12), p.n);
    at += 30 + p.n.length + p.body.length;
  }
  const c = Buffer.concat(central), end = Buffer.alloc(18);
  end.writeUInt16LE(parts.length, 4); end.writeUInt16LE(parts.length, 6); end.writeUInt32LE(c.length, 8); end.writeUInt32LE(at, 12);
  return Buffer.concat([...out, c, Buffer.from('PK\x05\x06', 'latin1'), end]);
}
function crc(b) { let c = ~0; for (const x of b) { c ^= x; for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (0xEDB88320 & -(c & 1)); } return ~c >>> 0; }
const cell = (ref, v) => `<c r="${ref}" t="inlineStr"><is><t>${v}</t></is></c>`;
const xlsx = (name, buffer) => ({ name, mimeType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', buffer });

// ── Good work: the doors that must open ────────────────────────────────────────────────────────
let r = await chefProjet.post(`/api/projects/${co.siteA}/bordereau/versions`, { label: 'Version 1' });
const version = must(r, 'version').id;
t.add('good', 'Chef de projet', 'makes a version of the bordereau of his chantier', `${r.status}, « ${r.json.label} »`, r.status < 300);
const mine = must(await chefProjet.post(`/api/projects/${co.siteA}/ouvrages`, { name: 'Lot commun R1', type: 'AUTRE' }), 'ouvrage');
t.add('good', 'Chef de projet', 'adds an ouvrage on his chantier', mine.name, !!mine.id);
const list = excel(`<row r="1">${cell('A1', 'Code')}${cell('B1', 'Désignation')}${cell('C1', 'Unité')}</row><row r="2">${cell('A2', 'B200')}${cell('B2', 'Bride DN 200')}${cell('C2', 'U')}</row>`);
await achat.go('/stock/articles/importer');
await achat.page.locator('input[type=file]').first().setInputFiles([xlsx('articles.xlsx', list)]);
await achat.quiet();
await achat.page.waitForTimeout(800);
t.add('good', 'Achat', 'imports an Excel of articles', (await achat.text()).includes('Bride DN 200') ? 'the line « Bride DN 200 » is shown before it is saved' : (await achat.text()).slice(-200), (await achat.text()).includes('Bride DN 200'));
await achat.shot('27-01-un-bon-excel');
const pay = { key: id(), kind: 'OUT', send: true, amount: 700, date: today(), fromPotId: co.bank, projectId: co.siteA, paymentMode: 'VIREMENT', partyId: co.st1, label: '=2+3 Avance ST-1', noInvoiceReason: 'Document à venir' };
const payment = must(await finance.post('/api/cash/operations', pay), 'paiement').id;

// ── Mistakes of people ─────────────────────────────────────────────────────────────────────────
const step = (await gerant.get('/api/my-actions?size=100&type=CASH_MOVEMENT')).json.items.find(x => x.subjectId === payment);
const visa = p => p.post(`/api/processes/${step.instanceId}/steps/${step.stepInstanceId}/complete`);
const two = await Promise.all([visa(gerant), visa(chefProjet), visa(gerant)]);
const won = two.filter(x => x.status < 300).length, lost = two.find(x => x.status >= 300);
t.add('mistake', 'Gérant and Chef de projet', 'approve the same payment at the same second, one of them presses twice', `${won} accepted; the others read « ${lost?.says} »`, won === 1 && two.every(x => x.status < 500));

const theirs = sql(`insert into ouvrage (org_id, project_id, name, type, created_by) values ('${co.org}', '${co.siteB}', 'Réservoir R9', 'RESERVOIR', '${co.people.gerant.id}') returning id`).split('\n')[0];
r = await chefProjet.call('DELETE', `/api/projects/${co.siteB}/ouvrages/${theirs}`);
t.add('mistake', 'Chef de projet of PRJ-A', 'deletes an ouvrage of PRJ-B, where he does not work', `${r.status} ${r.says}`, r.status === 404 && count(`ouvrage where id = '${theirs}'`) === '1');
r = await chefProjet.post(`/api/projects/${co.siteB}/bordereau/versions`, { label: 'Par erreur' });
t.add('mistake', 'Chef de projet of PRJ-A', 'makes a version of the bordereau of PRJ-B', `${r.status} ${r.says}`, r.status === 404 && count(`bordereau_version where project_id = '${co.siteB}'`) === '0');
await chefProjet.go(`/projects/${co.siteB}`);
await chefProjet.page.waitForTimeout(600);
t.add('mistake', 'Chef de projet of PRJ-A', 'opens the page of PRJ-B from a link somebody sent him', (await chefProjet.text()).split('\n').filter(x => /introuvable|accès|pas/i.test(x)).slice(0, 2).join(' '), /introuvable|pas accès|n'existe/i.test(await chefProjet.text()) && !(await chefProjet.text()).includes('Réservoir'));
await chefProjet.shot('27-02-un-chantier-qui-n-est-pas-a-moi');
await chefChantier.go('/tresorerie/prevision');
await chefChantier.page.waitForTimeout(600);
t.add('mistake', 'Chef de chantier', 'types the address of the bank forecast', new URL(chefChantier.page.url()).pathname, !(await chefChantier.text()).includes('Compte principal'));
await chefChantier.shot('27-03-une-page-sans-le-droit');
r = await finance.put(`/api/cash/pots/${co.bank}/holder`, { userId: co.people.chefChantier.id });
t.add('mistake', 'Finance', 'names who holds the money, which only the gérant and the direction do', `${r.status} ${r.says}`, r.status === 403);
r = await gerant.put(`/api/cash/pots/${co.bank}/holder`, { userId: co.people.chefChantier.id });
t.add('mistake', 'Gérant', 'gives a holder to a bank account', `${r.status} ${r.says}`, r.status === 400);

const nobody = await Person.signIn(co.people.bureau2);
sql(`update app_user set is_active = false where id = '${co.people.bureau2.id}'`);
sql(`delete from spring_session where principal_name = '${co.people.bureau2.email}'`);
r = await nobody.get('/api/voices');
t.add('mistake', 'Bureau 2, who left the company', 'goes on with the page still open', `${r.status} ${r.says}`, r.status === 401);

// ── Technical ──────────────────────────────────────────────────────────────────────────────────
const swollen = excel(' '.repeat(60_000_000));
await achat.go('/stock/articles/importer');
await achat.page.locator('input[type=file]').first().setInputFiles([xlsx('articles-gros.xlsx', swollen)]);
await achat.page.getByText('trop de lignes').first().waitFor({ timeout: 15_000 }).catch(() => {});
t.add('technical', 'Achat', `gives an Excel of ${Math.round(swollen.length / 1000)} KB that becomes 60 MB once opened`, (await achat.text()).split('\n').find(x => x.includes('trop de lignes')) ?? 'nothing said', (await achat.text()).includes('trop de lignes'));
await achat.shot('27-04-un-excel-qui-gonfle');
const line = `<row>${cell('A1', 'T200')}${cell('B1', 'Tube DN 200 PN 16')}${cell('C1', 'ML')}<c r="D1"><v>12</v></c></row>`;
const long = excel(line.repeat(200_000));
r = await achat.form('/api/imports/items/preview', 'x', {}, 'file', [xlsx('200000-lignes.xlsx', long)]);
t.add('technical', 'Achat', 'gives an Excel of 200 000 lines', `${r.status} ${r.says}`, r.status === 400 && r.code === 'EXCEL_TOO_BIG');
r = await achat.form('/api/imports/items/preview', 'x', {}, 'file', [xlsx('photo.xlsx', Buffer.from('ceci n\'est pas un Excel'))]);
t.add('technical', 'Achat', 'gives a text renamed .xlsx', `${r.status} ${r.says}`, r.status === 400);
r = await achat.post('/api/imports/items/preview', { a: 1 });
t.add('technical', 'A program', 'sends words where a file is expected', `${r.status} ${r.says}`, r.status === 415);
r = await gerant.call('GET', '/api/cash/movements/export', undefined, { Accept: 'text/csv' });
const cells = r.text.split('\n').find(x => x.includes('Avance ST-1')) ?? '';
t.add('technical', 'Somebody', 'writes « =2+3 » at the start of a label, the gérant opens the export in Excel', cells.trim(), cells.includes("'=2+3 Avance ST-1"));
const paper = must(await gerant.get(`/api/dossiers/PAYMENT/${payment}`), 'dossier');
const doors = { 'the payment': `/api/cash/movements/${payment}`, 'its dossier': `/api/dossiers/PAYMENT/${payment}`, 'the PDF of the dossier': `/api/dossiers/PAYMENT/${payment}/pdf`, 'its bon': `/api/cash/vouchers/${payment}/pdf`, 'the chantier': `/api/projects/${co.siteA}`, 'the bordereau': `/api/projects/${co.siteA}/bordereau/versions` };
const said = {};
for (const [k, a] of Object.entries(doors)) said[k] = [(await stranger.get(a)).status, (await autreChantier.get(a)).status];
t.add('technical', 'Gérant of another company', `tries the addresses of ${Object.keys(doors).join(', ')}`, Object.values(said).map(x => x[0]).join(', '), paper && Object.values(said).every(x => x[0] === 404));
t.add('technical', 'Chef de chantier of PRJ-B', 'tries the same addresses', Object.values(said).map(x => x[1]).join(', '), Object.values(said).every(x => x[1] === 404 || x[1] === 403));
r = await stranger.post(`/api/projects/${other.siteA}/bordereau/versions`, { label: 'V', documentId: id() });
t.add('technical', 'Gérant of another company', 'ties his bordereau to a document that is not his', `${r.status} ${r.says}`, r.status === 404);
const gone = createRequire(import.meta.url)('node:http');
const bare = await new Promise(ok => gone.get(`${URL_}/api/projects`, x => { x.resume(); ok(x.statusCode); }));
t.add('technical', 'Somebody without sign-in', 'asks for the list of the chantiers', bare, bare === 401);
await stranger.context.clearCookies();
await stranger.go(`/dossier/paiement/${payment}`);
await stranger.page.waitForTimeout(500);
t.add('technical', 'Somebody without sign-in', 'opens the link of a payment', new URL(stranger.page.url()).pathname, stranger.page.url().includes('/login'));
await gerant.go('/a-ecouter');
t.add('good', 'Everybody', 'the server still answers after these files', (await gerant.get('/api/auth/me')).status, true);

const bad = t.end(gerant, finance, achat, magasin, bureau, chefProjet);
await done();
process.exit(bad ? 1 : 0);
