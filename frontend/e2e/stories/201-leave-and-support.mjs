/**
 * T201 (docs/modules/platform/partir-et-support.md): every company of the server leaves with its data, and the support comes in for some hours.
 * Played by the gérant of each company, a finance person, and somebody of the support who has no account. Invented data only: it writes a second gérant in each company of this database.
 */
import { execFileSync } from 'node:child_process';
import { join } from 'node:path';
import { randomUUID } from 'node:crypto';
import { OUT, Person, SECRET, Table, company, done, id, must, open, sql } from './lib.mjs';

const t = new Table('201-leave-and-support'), co = company('SOC-201 Travaux'), twin = company('SOC-201 Travaux');
const P = co.people, boss = await Person.signIn(P.gerant), finance = await Person.signIn(P.finance);
const flat = s => s.replace(/\s+/g, ' ');
const said = async (p, re) => flat(await p.text()).match(re)?.[0] ?? 'nothing said';
const both = (p, name, near) => p.shot(`201-${name}`, [1280, 390], near);
const check = (zip, words) => JSON.parse(execFileSync('python3', [join(import.meta.dirname, 'takeout-check.py'), zip, ...words], { encoding: 'utf8', maxBuffer: 1 << 28 }));

// ── A. The company takes everything ──
await boss.go('/entreprise?onglet=donnees'); await boss.see('Voulez-vous tout emporter ?');
await both(boss, '1-mes-donnees');
t.add('good', 'Gérante', 'opens « Mes données »', await said(boss, /Télécharger tout : [\d ]+ lignes? et [\d ]+ fichiers?/), true);
await boss.page.locator('#to-pass').fill('mauvais'); await boss.press(/Télécharger tout/); await boss.see('Mot de passe incorrect.');
t.add('mistake', 'Gérante', 'types a wrong password', await said(boss, /Mot de passe incorrect\./), sql(`select count(*) from data_takeout where org_id = '${co.org}'`) === '0');
await boss.page.locator('#to-pass').fill(SECRET);
const [mine] = await Promise.all([boss.page.waitForEvent('download'), boss.press(/Télécharger tout/)]);
const zip = join(OUT, '201-mine.zip'); await mine.saveAs(zip);
let c = check(zip, [co.org, twin.org]);
await boss.go('/entreprise?onglet=donnees'); await boss.see('Déjà emportées'); await both(boss, '2-emportees', 'text=Déjà emportées');
t.add('good', 'Gérante', 'types the good one: one folder comes', `${mine.suggestedFilename()}, ${Object.keys(c.sheets).length} lists. ${await said(boss, /aujourd'hui, .*?Parti en entier/)}`, !c.broken && c.found.length === 1 && c.found[0] === co.org);
t.add('good', 'Gérante', 'looks for the other company of the same name in the folder', 'nothing of it', !c.found.includes(twin.org));

let r = await finance.get('/api/company/takeout');
await finance.go('/entreprise?onglet=donnees');
t.add('mistake', 'Finance', 'opens the address of the page', `${r.status} ${r.says}`, r.status === 403 && !(await finance.text()).includes('Télécharger tout'));
const taken = sql(`select id from data_takeout where org_id = '${co.org}' limit 1`);
const other = await Person.signIn(twin.people.gerant);
r = await other.get(`/api/company/takeout/${taken}/file`);
t.add('mistake', 'Gérant of the other company', 'uses the address of this download', `${r.status} ${r.says}`, r.status === 404);
sql(`update data_takeout set asked_at = now() - interval '11 minutes' where id = '${taken}'`);
r = await boss.get(`/api/company/takeout/${taken}/file`);
t.add('mistake', 'Gérante', 'opens yesterday\'s address again', `${r.status} ${r.says}`, r.status === 409);

// ── B. Every company of the server ──
const all = sql('select id from organization order by created_at').split('\n');
const TABLES = { project: '2 Chantiers et prix.xlsx > Chantiers', cash_movement: '4 Argent.xlsx > Opérations', facture: '3 Achats et stock.xlsx > Factures reçues', site_entry: '7 Terrain.xlsx > Envois du terrain',
  sub_contract: '5 Sous-traitants.xlsx > Contrats', purchase_order: '3 Achats et stock.xlsx > Bons de commande', mkt_decompte: '6 Clients.xlsx > Décomptes', document: '2 Chantiers et prix.xlsx > Documents',
  sub_attachment_line: '5 Sous-traitants.xlsx > Lignes des attachements', stock_move: '3 Achats et stock.xlsx > Mouvements de stock' };
let lines = 0, files = 0, lost = 0, wrong = [];
for (const org of all) {
  const who = { id: randomUUID(), name: 'Gérant pour voir', email: `voir-${randomUUID().slice(0, 8)}@essai.invalid` };
  sql(`insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password) select '${who.id}', '${org}', '${who.email}', password_hash, '${who.name}', true, true, false from app_user where id = '${P.gerant.id}'`);
  sql(`update second_step_setting set who = 'NOBODY' where org_id = '${org}'`);
  const p = await Person.signIn(who), n = id();
  must(await p.post('/api/company/takeout', { id: n, password: SECRET }), 'ask');
  const [d] = await Promise.all([p.page.waitForEvent('download'), p.page.evaluate(u => { const a = document.createElement('a'); a.href = u; a.download = ''; a.click(); }, `/api/company/takeout/${n}/file`)]);
  const at = join(OUT, '201-one.zip'); await d.saveAs(at);
  c = check(at, all);
  if (c.broken || c.found.join() !== org) wrong.push(`${org}: ${c.broken ?? ''} found ${c.found}`);
  for (const [table, sheet] of Object.entries(TABLES)) {
    const real = +sql(table === 'sub_attachment_line' ? `select count(*) from ${table} where org_id = '${org}'` : `select count(*) from ${table} where org_id = '${org}'`);
    if (c.sheets[sheet] !== real) wrong.push(`${org} ${table}: ${c.sheets[sheet]} for ${real}`);
  }
  const row = sql(`select lines, files, missing from data_takeout where id = '${n}'`).split('|').map(Number);
  if (row[1] !== c.files.length) wrong.push(`${org} files: ${c.files.length} for ${row[1]}`);
  lines += row[0]; files += row[1]; lost += row[2];
  await p.context.close();
}
t.add('good', `The gérants of the ${all.length} companies of the server`, 'each takes the data of the company', wrong.length ? wrong.slice(0, 3).join(' ; ') : `${lines} lines, ${files} files, ${lost} named as missing; ten lists counted against the database, no number of another company`, !wrong.length);

// ── C. The support ──
await boss.go('/entreprise?onglet=support'); await boss.see('Pour combien d\'heures ouvrez-vous la porte ?');
await both(boss, '3-ouvrir');
await boss.press('2 heures'); await boss.page.locator('#su-why').fill('Une facture ne passe pas');
t.add('good', 'Gérante', 'chooses two hours and says why', await said(boss, /Ouvrir jusqu'à \S+/), true);
await boss.press(/Ouvrir jusqu'à/); await boss.see('Donnez ce code');
await both(boss, '4-le-code');
const code = (await boss.page.locator('.code').innerText()).trim();
t.add('good', 'Gérante', 'opens', await said(boss, /La porte est ouverte jusqu'à \S+/), /^[2-9A-Z]{4}-[2-9A-Z]{4}-[2-9A-Z]{4}$/.test(code));
r = await boss.post('/api/company/support', { id: id(), reason: 'Encore', hours: 4, roleId: sql(`select id from role where code = 'FINANCE' and org_id is null`), projectId: null });
t.add('mistake', 'Gérante', 'opens a second one on another computer', `${r.status} ${r.says}`, r.status === 409);

const aid = new Person(); aid.who = { name: 'Support' }; aid.errors = [];
aid.context = await (await open()).newContext({ viewport: { width: 1280, height: 900 }, deviceScaleFactor: 2, locale: 'fr-FR', timezoneId: 'Africa/Tunis', baseURL: process.env.HYDRA_URL });
aid.page = await aid.context.newPage();
aid.page.on('pageerror', e => aid.errors.push(`navigateur: ${e.message}`));
aid.page.on('response', x => { if (x.url().includes('/api/') && x.status() >= 500) aid.errors.push(`${x.status()} ${x.url()}`); });
await aid.go('/support'); await both(aid, '5-page-du-support');
await aid.page.locator('#s-code').fill('AAAA-BBBB-CCCC'); await aid.page.locator('#s-name').fill('Aide Une'); await aid.press('Entrer'); await aid.see('Ce code n\'ouvre rien');
t.add('mistake', 'Support', 'types a wrong code', await said(aid, /Ce code n'ouvre rien.*?gérant\./), true);
await aid.page.locator('#s-code').fill(code.toLowerCase().replaceAll('-', ' ')); await aid.press('Entrer'); await aid.see('Support : lecture seule');
await both(aid, '6-le-support-lit');
t.add('good', 'Support', 'types the code, in small letters', await said(aid, /Support : lecture seule.*?»\./), true);
await aid.go('/tresorerie/factures'); await aid.go('/tresorerie/a-payer');
r = await aid.post('/api/parties', { name: 'X', type: 'SUPPLIER' });
t.add('mistake', 'Support', 'tries to write a supplier', `${r.status} ${r.says}`, r.status === 403);
r = await aid.get('/api/sites/export');
t.add('mistake', 'Support', 'tries to take an Excel', `${r.status} ${r.says}`, r.status === 409);
r = await aid.get('/api/company/takeout');
t.add('mistake', 'Support', 'tries to take the data of the company', `${r.status} ${r.says}`, r.status === 403);

await boss.press('Voir où il en est'); await boss.see('Ce qu\'il a lu'); await boss.quiet(); await both(boss, '7-ce-qu-il-a-lu');
t.add('good', 'Gérante', 'looks at what was read', await said(boss, /Ce qu'il a lu.*?(?=Un souci)/), (await boss.text()).includes('Aide Une'));
const people = (await boss.get('/api/users')).text;
t.add('good', 'Gérante', 'opens the list of the people', 'the support is not in it', !people.includes('Support HYDRA'));

sql(`update support_access set opened_at = now() - interval '2 hours', ends_at = now() - interval '1 second' where org_id = '${co.org}' and closed_at is null`);
await aid.go('/tresorerie/a-payer').catch(() => null); await aid.see('L\'accès est terminé'); await both(aid, '8-l-heure-est-passee');
t.add('good', 'Support', 'opens one more page after the hour', await said(aid, /L'accès est terminé\..*?gérant\./), true);
await boss.go('/entreprise?onglet=support'); await boss.see('Fermé tout seul'); await both(boss, '9-ferme-tout-seul', 'text=Les fois d\'avant');
t.add('good', 'Gérante', 'comes back later', await said(boss, /Une facture ne passe pas.*?Fermé tout seul à \S+/), true);
await boss.go('/audit'); await boss.see('Accès du support fermé tout seul');
t.add('good', 'Gérante', 'reads the history', sql(`select string_agg(action, ', ' order by created_at) from event_log where org_id = '${co.org}' and (action like 'SUPPORT%' or action like 'DATA_T%')`), true);

const bad = t.end(boss, finance, other, aid);
await done();
process.exit(bad ? 1 : 0);
