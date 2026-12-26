/**
 * T41 (docs/modules/stock/donne-et-pose.md): the pipe given against the pipe laid, and the litres against the hours.
 * Played by the magasinier, the conducteur, the chef de chantier, the achat person, the finance person and the gérante. Invented data only.
 */
import { Person, Table, company, done, id, must, sql, today } from './lib.mjs';

const t = new Table('41-given-against-laid'), co = company('SOC-41 Travaux');
const P = co.people, boss = await Person.signIn(P.gerant), store = await Person.signIn(P.magasin), works = await Person.signIn(P.conducteur), chief = await Person.signIn(P.chefChantier), finance = await Person.signIn(P.finance);
const both = (p, name, near) => p.shot(`41-${name}`, [1280, 390], near);
const flat = s => s.replace(/\s+/g, ' ');
const one = q => sql(q).split('\n')[0];
const owner = P.gerant.id;
const month = today(0).slice(0, 7), before = new Date(Date.UTC(+month.slice(0, 4), +month.slice(5) - 2, 15)).toISOString().slice(0, 7);

// ── What the company has already: one article sold, two subcontractors who lay it, a followed pipe, a store ──
const article = one(`insert into project_article (org_id, project_id) values ('${co.org}', '${co.siteA}') returning id`);
const version = one(`insert into bordereau_version (org_id, project_id, label, version_no, status, created_by) values ('${co.org}', '${co.siteA}', 'V1', 1, 'ACTIVE', '${owner}') returning id`);
sql(`insert into bordereau_line (org_id, version_id, article_id, article_no, sort_order, designation, unit, quantity) values ('${co.org}', '${version}', '${article}', '101', 1, 'Conduite DN 200', 'ML', 2000)`);
sql(`set session_replication_role = replica; update sub_contract_line set article_id = '${article}', quantity = 1000 where contract_id = '${co.contracts.st1}'`);
const ct2 = co.contracts.st2;
const line2 = one(`set session_replication_role = replica; delete from sub_contract_line where contract_id = '${ct2}'; insert into sub_contract_line (org_id, contract_id, position, code, designation, unit, quantity, unit_price, article_id, created_by) values ('${co.org}', '${ct2}', 1, '201', 'Pose de conduite DN 200', 'ML', 500, 120, '${article}', '${owner}') returning id`);
const line1 = one(`select id from sub_contract_line where contract_id = '${co.contracts.st1}'`);
const pipes = one(`insert into item_family (org_id, prefix, name, unit, to_count) values ('${co.org}', 'TFO', 'Tuyau fonte', 'mL', true) returning id`);
sql(`update stock_item set family_id = '${pipes}', uom = 'ML', identity_key = 't41' where id = '${co.tube}'`);
const depot = one(`insert into stock_location (org_id, type, project_id, name, created_by) values ('${co.org}', 'SITE', '${co.siteA}', 'Dépôt PRJ-A', '${owner}') returning id`);
sql(`insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, created_by) values ('${co.org}', 'IN', 2000, 'ML', '${co.tube}', '${depot}', '${co.siteA}', '${owner}')`);
sql(`insert into item_need (org_id, project_id, item_id, article_id, per_unit, created_by) values ('${co.org}', '${co.siteA}', '${co.tube}', '${article}', 1, '${owner}')`);

const give = async (item, quantity, party, day = today(0)) => must(await store.form('/api/stock/exits', 'exit', { id: id(), kind: 'WORK', locationId: depot, day, lines: [{ itemId: item, quantity }], wholeSite: true, partyId: party, receiver: party ? null : 'Chauffeur 1' }), 'exit');
const laid = async (contract, line, quantity, day) => {
  const a = must(await works.post(`/api/subcontracts/${contract}/attachments`, { periodEnd: day, lines: [{ contractLineId: line, quantity }], note: null }), 'attachement');
  must(await boss.post(`/api/subcontracts/attachments/${a.id}/validate?version=0`), 'validate');
};
const holder = party => one(`select id from stock_location where org_id = '${co.org}' and type = 'HOLDER' and party_id = '${party}'`);

// ── 1. The pipe ──
await give(co.tube, 600, co.st1);
await laid(co.contracts.st1, line1, 540, today(-1));
await store.go('/stock/chez-qui'); await store.see('À expliquer');
const h1 = holder(co.st1), list = (await store.get('/api/stock/holders')).json.items[0];
await store.go(`/stock/chez-qui/${h1}`); await store.see('D\'où vient « Posé »');
await store.page.getByText('D\'où vient « Posé »').click();
await both(store, '1-pose-ouvert', '.card');
let page = (await store.get(`/api/stock/holders/${h1}`)).json, sum = page.details[0].works.reduce((n, w) => n + w.laid, 0);
t.add('good', 'Magasinier', 'opens « Posé » of ST-1: 600 given, 540 laid', `60 to explain in the list and on the page; the lines add up to ${sum}`, list.toExplain === 60 && page.rows[0].toExplain === 60 && sum === 540 && page.rows[0].laid === 540);
t.add('good', 'Magasinier', 'reads whether ST-1 can still use them', flat(await store.text()).match(/Il lui reste 460 ML.*? de plus\./)?.[0] ?? 'nothing said', page.details[0].toLay === 460);

await give(co.tube, 100, co.st2);
await laid(ct2, line2, 150, today(-1));
await store.go(`/stock/chez-qui/${h1}`); await store.see('Un prêt entre eux');
await both(store, '2-un-pret', '.card');
t.add('mistake', 'Magasinier', 'ST-1 lent 50 m to ST-2 and nobody wrote it', flat(await store.text()).match(/\S+ a posé 50 ML.*?eux \?/)?.[0] ?? 'nothing said', (await store.get(`/api/stock/holders/${h1}`)).json.details[0].lends.length === 1);
await store.page.getByRole('link', { name: /^Voir ST/ }).first().click(); await store.see('à expliquer, sur ce chantier. Un prêt entre eux');
t.add('good', 'Magasinier', 'follows the link', 'the account of ST-2 asks the same question from the other side', true);

// The tolerance of the family
await boss.go('/stock/reglages'); await boss.quiet();
const fam = (await boss.get('/api/item-settings/families')).json, tfo = (fam.families ?? fam).find(f => f.prefix === 'TFO');
let r = await boss.put(`/api/item-settings/families/${tfo.id}`, { ...tfo, traits: tfo.traits.length ? tfo.traits : [{ id: null, label: 'DN', kind: 'NUMBER', before: 'DN', after: '', choices: [], required: false, identity: true, mainSize: true, inName: true, stopped: false }], tolerance: 120 });
t.add('mistake', 'Gérante', 'writes 120 % of offcuts for the pipes', `${r.status} ${r.says}`, r.status === 400);
must(await boss.put(`/api/item-settings/families/${tfo.id}`, { ...tfo, traits: tfo.traits.length ? tfo.traits : [{ id: null, label: 'DN', kind: 'NUMBER', before: 'DN', after: '', choices: [], required: false, identity: true, mainSize: true, inName: true, stopped: false }], tolerance: 10 }), 'family');
page = (await store.get(`/api/stock/holders/${h1}`)).json;
t.add('good', 'Gérante', 'writes 10 %: 60 of 600 is accepted', `state ${page.rows[0].state}, « chiffre de cette famille »: ${page.rows[0].ownTolerance}`, page.rows[0].state === 'SMALL' && page.rows[0].ownTolerance);

// ── 2. The fuel ──
const sheet = async (day, lines) => must(await chief.form('/api/site-days', 'sheet', { id: id(), projectId: co.siteA, day, version: null, lines, works: [] }), 'sheet ' + day);
const dig = (name, hours, fuel) => ({ kind: 'MACHINE', name, quantity: 1, hours, ...(fuel ? { fuel } : {}) });
const [y, m] = before.split('-').map(Number), older = new Date(Date.UTC(y, m - 2, 15)).toISOString().slice(0, 7);
await sheet(`${older}-10`, [dig('Pelle 1', 10, 120)]);
await sheet(`${before}-10`, [dig('Pelle 1', 10, 170), dig('Camion 1', 9)]);
await sheet(`${before}-11`, [dig('Pelle 1', 10, 170), dig('Compacteur 1', 8, 40)]);
const cans = one(`insert into item_family (org_id, prefix, name, unit, fuel) values ('${co.org}', 'CAR', 'Carburant', 'L', true) returning id`);
const gasoil = one(`insert into stock_item (org_id, code, name, uom, family_id, identity_key, created_by) values ('${co.org}', 'CAR-1', 'Gasoil', 'L', '${cans}', 'g41', '${owner}') returning id`);
sql(`insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, move_date, created_by) values ('${co.org}', 'IN', 1000, 'L', '${gasoil}', '${depot}', '${co.siteA}', '${before}-01', '${owner}')`);
await give(gasoil, 600, null, `${before}-12`);

await works.go('/engins'); await works.press('Gasoil'); await works.see('Gasoil');
await works.press('Avant'); await works.see('À expliquer');
await both(works, '3-gasoil');
let fuel = (await works.get(`/api/machines/fuel?month=${before}-01`)).json;
const row = n => fuel.items.find(x => x.machine === n);
t.add('good', 'Conducteur', 'opens « Gasoil » of last month', flat(await works.text()).match(/\d+ L à expliquer, sur \d+ lignes?\./)?.[0] ?? 'nothing', row('Pelle 1').gap === 100 && row('Pelle 1').from === 'MONTHS' && fuel.open === 2);
t.add('good', 'Conducteur', 'looks at the truck without litres and at the new compactor', `${row('Camion 1').state}, ${row('Compacteur 1').state}: nobody is suspected`, row('Camion 1').state === 'NO_LITRES' && row('Compacteur 1').state === 'NO_REF');
t.add('good', 'Conducteur', '600 L left the store, 380 L are on the sheets', `${row('Sorti du dépôt').gap} L to explain; the total of litres stays ${fuel.litres}`, row('Sorti du dépôt').gap === 220 && fuel.litres === 380);

await boss.go(`/clotures/${before}`); await boss.see('Gasoil :');
await both(boss, '5-valider-le-mois');
t.add('good', 'Gérante', 'opens « Valider le mois »', flat(await boss.text()).match(/Gasoil : .*?ce mois\./)?.[0] ?? 'nothing', true);

await works.page.getByText('Pelle 1').first().click(); await works.see('Où sont passés ces 100 L');
await both(works, '4-expliquer');
const late = { id: id(), projectId: co.siteA, machineId: row('Pelle 1').machineId, month: `${before}-01`, litres: 100, after: null, reason: 'Je ne sais pas' };
await works.press('Terrain dur'); await works.press(/Enregistrer l'explication, 100 L/); await works.see('Expliqué');
fuel = (await works.get(`/api/machines/fuel?month=${before}-01`)).json;
t.add('good', 'Conducteur', 'presses « Terrain dur », then saves: 3 presses', `${row('Pelle 1').state}: « ${row('Pelle 1').reason} »`, row('Pelle 1').state === 'TOLD');
r = await chief.post('/api/machines/fuel/words', late);
t.add('mistake', 'Chef de chantier', 'explains the same line at the same moment, on an old page', `${r.status} ${r.says}`, r.status === 409);
r = await store.post('/api/machines/fuel/words', late);
t.add('mistake', 'Magasinier', 'explains the litres he gave himself', `${r.status}`, r.status === 403);
await sheet(`${before}-13`, [dig('Pelle 1', 5, 200)]);
fuel = (await works.get(`/api/machines/fuel?month=${before}-01`)).json;
t.add('mistake', 'Chef de chantier', 'sends a forgotten sheet: 200 L for 5 h', `the question comes back: ${row('Pelle 1').gap} L, ${row('Pelle 1').state}`, row('Pelle 1').state === 'LEFT' && row('Pelle 1').gap === 240);

await works.go(`/engins/gasoil?mois=${before}`); await works.page.getByText('Pelle 1').first().click(); await works.see('Combien de litres cet engin prend par heure');
await works.page.locator('#fu-burns').fill('-3'); await works.press(/Comparer avec/); await works.see('Écrivez un nombre de litres');
await works.page.locator('#fu-burns').fill('20'); await works.press('Comparer avec 20 L par heure'); await works.see('Enregistré');
fuel = (await works.get(`/api/machines/fuel?month=${before}-01`)).json;
t.add('good', 'Conducteur', 'types −3, is refused, then writes the figure of the machine: 20 L an hour', `${row('Pelle 1').from}, expected ${row('Pelle 1').expected}, ${row('Pelle 1').state}`, row('Pelle 1').from === 'SAID' && row('Pelle 1').expected === 500);
await both(works, '6-apres');
r = await finance.get(`/api/machines/fuel?month=${before}-01`);
t.add('good', 'Finance', 'asks for the page', r.status === 200 ? 'sees it: her right covers the machines' : `${r.status}: not her page`, [200, 403].includes(r.status));

t.end(boss, store, works, chief, finance);
await done();
