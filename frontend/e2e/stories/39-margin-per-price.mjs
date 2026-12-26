/**
 * T39 (docs/modules/market/marge-par-prix.md): on which price do we lose money? Before the work, then after the first décompte.
 * Played by the gérante, the chef de projet, the finance person, the conducteur, the chef de chantier and the achat person. Invented data only.
 */
import { Person, Table, company, done, id, must, sql, today } from './lib.mjs';

const t = new Table('39-margin-per-price'), co = company('SOC-39 Travaux');
const P = co.people, boss = await Person.signIn(P.gerant), chief = await Person.signIn(P.chefProjet), finance = await Person.signIn(P.finance), works = await Person.signIn(P.conducteur), site = await Person.signIn(P.chefChantier);
const both = (p, name, near) => p.shot(`39-${name}`, [1280, 390], near);
const flat = s => s.replace(/\s+/g, ' ');
const one = q => sql(q).split('\n')[0];
const said = async (p, re) => flat(await p.text()).match(re)?.[0] ?? 'nothing said';
const cents = n => Math.round(n * 1000);
const url = `/api/projects/${co.siteA}/margin`, end = today(-5);

// ── What the company has already: a bordereau of four prices, a client, two subcontractors ──
await chief.go(`/couts/marge?projectId=${co.siteA}`); await chief.see('Ce chantier n\'a pas de marché client');
t.add('good', 'Chef de projet', 'opens the page of a chantier without a client market', await said(chief, /Ce chantier n'a pas de marché client/), true);
const version = one(`insert into bordereau_version (org_id, project_id, label, version_no, status, created_by) values ('${co.org}', '${co.siteA}', 'V1', 1, 'ACTIVE', '${P.gerant.id}') returning id`);
const price = (no, name, unit, quantity, amount) => {
  const a = one(`insert into project_article (org_id, project_id) values ('${co.org}', '${co.siteA}') returning id`);
  sql(`insert into bordereau_line (org_id, version_id, section_path, article_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', array['Conduite'], '${a}', '${no}', ${no}, '${name}', '${unit}', ${quantity}, ${amount})`);
  return a;
};
const pipe = price('101', 'Conduite DN 200 fourniture et pose', 'ML', 1000, 150), trench = price('102', 'Tranchée en terrain ordinaire', 'M3', 2000, 18), bed = price('103', 'Lit de sable', 'M3', 400, 40), valve = price('104', 'Vanne DN 200', 'U', 6, 900);
const client = one(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'MO-39') returning id`);
const market = must(await boss.post('/api/markets', { projectId: co.siteA, partyId: client, reference: 'M-39', vatRate: 19, retentionRate: 10, retentionBase: 'TTC', rsRate: 1.5, vatWithholdingRate: 25, advanceAmount: 0, advanceRecoveryRate: 0 }), 'market').id;
const line = (contract, article, unit, quantity, amount) => one(`insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, article_id, created_by) values ('${co.org}', '${contract}', (select count(*) + 1 from sub_contract_line where contract_id = '${contract}'), 'Travail', '${unit}', ${quantity}, ${amount}, '${article}', '${P.gerant.id}') returning id`);
sql(`delete from sub_contract_line where contract_id = '${co.contracts.st1}'`);
const dig = line(co.contracts.st1, trench, 'm3', 2000, 21), lay = line(co.contracts.st2, pipe, 'ml', 1000, 35);

// ── 1. Before the work ──
await chief.go(`/couts?projectId=${co.siteA}`); await chief.page.getByRole('link', { name: 'Marge par prix' }).click(); await chief.see('Acheté plus cher que vendu');
await both(chief, '1-avant-les-travaux');
let page = (await chief.get(url)).json;
t.add('mistake', 'Chef de projet', 'the trench is sold 18 and given to ST-1 at 21', await said(chief, /Prévision : .*? TND de perte\./), page.ahead === 6000 && page.margin === null);
await boss.go(`/sous-traitants/${co.contracts.st1}?onglet=contrat`); await boss.see('Prix plus haut que celui du client');
await boss.page.locator('hydra-button').getByRole('button', { name: 'Marquer signé' }).click(); await boss.see('Marquer ce contrat signé ?');
await both(boss, '2-avant-de-signer');
t.add('mistake', 'Gérante', 'wants to mark this contract signed', await said(boss, /Marquer ce contrat signé \?.*?avenant\./), (await boss.text()).includes('21,000 TND HT pour 18,000 TND au plus'));
await boss.press('Annuler');
must(await boss.put('/api/controls/SUB_PRICE_RULE', { mode: 'BLOCK', fromAmount: null, limit: null }), 'control');
const proofs = (await boss.get(`/api/subcontracts/${co.contracts.st1}/proofs`)).json;
let r = await boss.post(`/api/subcontracts/${co.contracts.st1}/proofs/sign`, { signedOn: today(-6), version: proofs.version, reason: null });
t.add('mistake', 'Gérante', 'the company blocks this case, and she signs all the same', `${r.status} ${r.says}`, r.status === 409);
must(await boss.put('/api/controls/SUB_PRICE_RULE', { mode: 'WARN', fromAmount: null, limit: null }), 'control');
must(await boss.post(`/api/subcontracts/${co.contracts.st1}/proofs/sign`, { signedOn: today(-6), version: proofs.version, reason: null }), 'sign');
t.add('good', 'Gérante', 'puts the rule back to « Prévenir » and signs', 'the warning stays in the history of the checks', sql(`select count(*) from control_pass where org_id = '${co.org}' and code = 'SUB_PRICE_RULE'`) === '1');

// ── 2. The work, the purchases, the first décompte ──
const laid = async (contract, l, quantity) => {
  const a = must(await works.post(`/api/subcontracts/${contract}/attachments`, { periodEnd: end, lines: [{ contractLineId: l, quantity }], note: null }), 'attachement');
  const v = await boss.post(`/api/subcontracts/attachments/${a.id}/validate?version=0`, { reason: 'Mesuré avec le client' }); must(v, 'validate');
};
await laid(co.contracts.st1, dig, 500); await laid(co.contracts.st2, lay, 400);
/** share: what the expense was bought for; null = nobody said it. */
const spend = async (amount, label, day, shares) => {
  const m = one(`insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, money_kind, label, status, created_by) values ('${co.org}', 'OUT', ${amount}, 'TND', '${day}', '${co.bank}', '${co.siteA}', 'REAL', '${label}', 'POSTED', '${P.finance.id}') returning id`);
  if (shares) must(await finance.put(`/api/costs/key/MOVEMENT/${m}`, { shares }), 'key ' + label);
  return m;
};
const lot = (a, percent) => ({ projectId: co.siteA, place: 'LOT', lot: 'Conduite', articleKey: a, nature: 'MATERIAUX', percent });
await spend(28000, 'Tubes DN 200', end, [lot(pipe, 100)]);
await spend(1000.001, 'Sable et grillage', end, [lot(pipe, 33.333333), lot(bed, 33.333333), lot(null, 33.333334)]);
await spend(2400, 'Gardien du chantier', end, [{ projectId: co.siteA, place: 'SITE', lot: null, articleKey: null, nature: 'DIVERS', percent: 100 }]);
const lost = await spend(650, 'Achat sans précision', end, null);
await spend(5000, 'Vannes', today(-1), [lot(valve, 100)]);
const bill = must(await boss.post(`/api/markets/${market}/decomptes`, { periodEnd: end, lines: [{ key: pipe, quantity: 400 }, { key: trench, quantity: 500 }] }), 'bill').id;
must(await boss.post(`/api/markets/decomptes/${bill}/issue`, { version: 0, reason: 'Mesuré avec le client' }), 'issue');

await boss.go(`/tableau-de-bord/chantiers/${co.siteA}`); await boss.quiet();
const board = (await boss.get(`/api/cash/insight/dashboard/projects/${co.siteA}`)).json.account.margin;
await boss.go(`/couts/marge?projectId=${co.siteA}`); await boss.see('Perd de l\'argent');
await both(boss, '3-marge-par-prix');
page = (await boss.get(url)).json;
const sum = page.items.reduce((n, x) => n + cents(x.left), 0), row = a => page.items.find(x => x.key === a);
t.add('good', 'Gérante', 'opens the page after the first décompte', await said(boss, /1 prix perd .*? TND\./), row(trench).state === 'LOSS' && row(trench).left === -1500 && page.items[0].key === trench);
t.add('good', 'Gérante', 'compares with the margin of the dashboard', `${board.amount} there; the ${page.items.length} lines add up to ${sum / 1000}`, sum === cents(board.amount) && cents(page.margin.amount) === cents(board.amount));
t.add('good', 'Gérante', 'the valves were paid after the last day billed', await said(boss, /Pas comptées ici : .*?décompte\./), page.margin.costAfter === 5000 && row(valve).state === 'NOTHING');
t.add('mistake', 'Finance', 'paid 650 and said nothing about it', await said(boss, /[\d ]+,\d+ TND de dépenses n'ont pas d'article.*?réalité\./), page.todo === 650);

await finance.go(`/couts/marge?projectId=${co.siteA}`); await finance.page.getByRole('link', { name: /^Imputer 650/ }).click(); await finance.see('Achat sans précision');
must(await finance.put(`/api/costs/key/MOVEMENT/${lost}`, { shares: [lot(trench, 100)] }), 'key');
page = (await finance.get(url)).json;
t.add('good', 'Finance', 'follows « Imputer » and says it was for the trench', `the trench loses ${-row(trench).left}, the margin of the chantier does not move`, row(trench).left === -2150 && cents(page.margin.amount) === cents(board.amount) && page.todo === 0);

await boss.go(`/couts/marge?projectId=${co.siteA}&status=LOSS`); await boss.see('Lignes trouvées');
await boss.page.getByText('102 · Tranchée', { exact: false }).first().click(); await boss.page.waitForURL(/articles/); await boss.quiet();
t.add('good', 'Gérante', 'filters « Perd de l\'argent », then opens the line', boss.page.url().includes(`/articles/${trench}`) ? 'the page of the price: contracts, work, expenses' : boss.page.url(), boss.page.url().includes(`/articles/${trench}`));
r = await boss.page.request.get(new URL(`${url}/export?status=LOSS`, boss.page.url()).href);
t.add('good', 'Gérante', '« Exporter Excel »', `${r.status()}, ${r.headers()['content-disposition']}`, r.status() === 200);

// ── 3. Who may not ──
r = await site.get(url);
t.add('mistake', 'Chef de chantier', 'asks for the page', `${r.status}: neither the price of the client nor the costs`, r.status === 403);
const other = await Person.signIn(P.autreChantier); r = await other.get(url);
t.add('mistake', 'Chef de chantier of PRJ-B', 'asks for the margin of PRJ-A', `${r.status}`, r.status === 403);
r = await works.get(url);
t.add('good', 'Conducteur', 'opens it on his chantier', r.status === 200 ? 'sees it' : `${r.status}`, r.status === 200);
r = await works.get(`/api/projects/${co.siteB}/margin`);
t.add('mistake', 'Conducteur', 'asks for the chantier of somebody else', `${r.status} ${r.says}`, r.status === 404);

t.end(boss, chief, finance, works, site);
await done();
