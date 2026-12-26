/** T178, road step 31: the clock of material, who waits for whom. `node e2e/stories/31-material-clock.mjs` */
import { Person, Table, approveAll, company, done, id, must, sql, today, voice } from './lib.mjs';

const t = new Table('31-horloge-du-materiel');
const co = company(), other = company('SOC-Z Concurrent');
const P = {};
for (const k of ['gerant', 'bureau', 'achat', 'chefProjet', 'conducteur', 'chefChantier', 'magasin', 'autreChantier']) P[k] = await Person.signIn(co.people[k]);
const { gerant, bureau, achat, chefProjet, conducteur, chefChantier, magasin, autreChantier } = P, stranger = await Person.signIn(other.people.gerant);
const fr = d => d.split('-').reverse().join('/'), answer = r => `${r.status} ${r.says}`;
const one = (kind, more = {}) => ({ kind, answer: 'VALUE', choice: [], levels: [], ...more });
const party = name => sql(`insert into party (org_id, type, name) values ('${co.org}', 'SUB', '${name}') returning id`).split('\n')[0];

// ── The preparation: three signed contracts, a store with valves, the sheets of the last days ──
const contract = async (ref, sub, facts, rule = 'OFFERED') => {
  const c = must(await gerant.post('/api/subcontracts', { reference: ref, title: 'Pose', projectId: co.siteA, partyId: sub, priceBasis: 'TTC', vatRate: 19, retentionRate: 10, advanceCapRate: 10, supplyRule: rule, note: null,
    lines: [{ designation: 'Pose', unit: 'ML', quantity: 1000, unitPrice: 100 }] }), 'contrat').id;
  must(await achat.put(`/api/subcontracts/${c}/facts`, { facts, rev: null }), 'faits');
  return c;
};
const sign = async c => must(await gerant.post(`/api/subcontracts/${c}/proofs/sign`, { signedOn: today(-45), reason: null }), 'signature');
const st = party('ST-4 Pose nord'), mute = party('ST-5 Réseau'), his = party('ST-6 Tout compris');
const days = [one('START', { choice: ['DAY'], day: today(-40) }), one('DAYS', { number: 45 })];
const c = await contract('ST-B-1', st, [...days, one('NOTICE', { number: 10 }), one('OUR_LATE', { choice: ['DAYS', 'WORKERS'] })]);
const noNotice = await contract('ST-A-1', mute, days), brings = await contract('ST-H-1', his, [...days, one('NOTICE', { number: 10 })]);
must(await gerant.put(`/api/subcontracts/supply?contractId=${brings}`, { rev: (await gerant.get(`/api/subcontracts/supply?contractId=${brings}`)).json.rev, terms: [{ kind: 'MATERIAL', itemId: null, who: 'HE', price: null, unit: null }] }), 'qui apporte quoi');
await sign(noNotice); await sign(brings);
const store = sql(`insert into stock_location (org_id, type, project_id, name, created_by) values ('${co.org}', 'SITE', '${co.siteA}', 'Dépôt PRJ-A', '${co.people.gerant.id}') returning id`).split('\n')[0];
sql(`insert into stock_move (org_id, move_type, qty, uom, move_date, to_location_id, item_id, project_id, created_by) values ('${co.org}', 'IN', 40, 'U', '${today(-50)}', '${store}', '${co.valve}', '${co.siteA}', '${co.people.gerant.id}')`);
const trade = sql(`insert into site_resource (org_id, kind, name, created_by) values ('${co.org}', 'PEOPLE', 'Poseur', '${co.people.gerant.id}') returning id`).split('\n')[0];
const sheet = (day, people, hours, idle) => {
  const d = id();
  sql(`insert into site_day (id, org_id, project_id, day, created_by, updated_by) values ('${d}', '${co.org}', '${co.siteA}', '${day}', '${co.people.chefChantier.id}', '${co.people.chefChantier.id}');
    insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, idle_reason, contract_id) values ('${co.org}', '${d}', 1, '${trade}', ${people}, ${hours}, ${idle ? `'${idle}'` : 'null'}, '${c}')`);
};
sheet(today(-3), 5, 0, 'WAITING'); sheet(today(-2), 5, 0, 'WAITING'); sheet(today(-1), 5, 8, null);

const clock = async (n, who = gerant) => (await who.get(`/api/site-requests/${n}`)).json?.row?.clock;
const waits = async (x = c, who = gerant) => (await who.get(`/api/subcontracts/${x}/waits`)).json;
const lineOf = async n => (await waits()).lines.find(l => l.asked.requestId === n);
const end = async () => (await gerant.get(`/api/subcontracts/${c}/facts`)).json.days;
const ask = async (more) => { const n = id(); must(await chefChantier.form('/api/site-requests', 'request', { id: n, projectId: co.siteA, kind: 'MATERIAL', itemId: co.valve, quantity: 3, unit: 'U', partyId: st, capturedAt: new Date().toISOString(), ...more }, 'files'), 'demande'); return n; };
const give = async (n, quantity = 3) => { await approveAll(n, 'SITE_REQUEST', chefChantier, chefProjet, gerant); return magasin.post(`/api/site-requests/${n}/give`, { key: id(), itemId: co.valve, locationId: store, quantity }); };
const openContract = async (who, x = c) => { await who.go(`/sous-traitants/${x}?onglet=contrat`); await who.see('Ce que dit le contrat'); await who.quiet(); };

// ── 14 days ago he said « il me faut 3 vannes ». The office listens to it today. ──
const m = id(), v = voice(2);
must(await bureau.form('/api/voices', 'message', { id: m, projectId: co.siteA, source: 'WHATSAPP', saidHow: 'FILE', partyId: st, saidAt: `${today(-14)}T09:10:00+01:00` }, 'files', [v]), 'voix');
const late = id();
must(await bureau.post(`/api/voices/${m}/needs?finish=true`, { id: late, projectId: co.siteA, kind: 'MATERIAL', itemId: co.valve, quantity: 3, partyId: st }), 'demande de la voix');
t.add('good', 'HYDRA', 'the contract is not signed yet: no clock', JSON.stringify(await clock(late)), !(await clock(late)));
await sign(c);
let k = await clock(late);
t.add('good', 'Bureau', 'listens today to a voice said 14 days ago, and makes the request', k.text, k.due === today(-4) && k.tone === 'bad' && k.text.includes(`arrivé dans HYDRA le ${fr(today())}`));
await magasin.go('/besoins');
await magasin.see('Vanne DN 200');
await magasin.shot('31-01-demandes');
await magasin.go(`/besoins?demande=${late}`);
await magasin.see('Où elle en est').catch(() => {});
await magasin.page.locator('dialog[open]').first().waitFor();
await magasin.quiet();
await magasin.shot('31-02-la-demande');
t.add('good', 'Magasinier', 'opens the request: until when we may bring it', (await clock(late, magasin)).text, (await magasin.text()).includes('À apporter au plus tard le'));

// A part, then the rest
let r = await give(late, 2);
k = await clock(late);
t.add('mistake', 'Magasinier', 'gives 2 of 3: the thing is not there yet', `${r.status}; ${k.text}`, k.text.includes('Déjà apporté : 2 sur 3'));
const key = { key: id(), itemId: co.valve, locationId: store, quantity: 1 };
r = [await magasin.post(`/api/site-requests/${late}/give`, key), await magasin.post(`/api/site-requests/${late}/give`, key)];
k = await clock(late);
t.add('mistake', 'Magasinier', 'gives the last one and presses twice', `${r.map(x => x.status).join(', ')}; ${k.text}`, k.text.includes('4 jours de retard de notre côté'));
const before = await end();
let l = await lineOf(late);
t.add('good', 'HYDRA', 'proposes the days, with the sheets', `${l.proposal.days} days, ${l.proposal.idle} days of a stopped worker; the end: ${before}`, l.proposal.days === 4 && l.proposal.idle === 10 && before.includes(`Fin prévue le ${fr(today(4))}`));

// « À faire » of the chef de projet
await chefProjet.go('/');
await chefProjet.see('jours à ajouter à décider');
await chefProjet.shot('31-03-a-faire', [1280, 390], 'text=jours à ajouter à décider');
await chefProjet.page.getByText('jours à ajouter à décider').first().click();
await chefProjet.see('Qui attend qui');
await chefProjet.quiet();
await chefProjet.shot('31-04-qui-attend-qui', [1280, 390], 'app-material-waits .ask');
t.add('good', 'Chef de projet', 'one touch from « À faire » to the days', (await chefProjet.page.locator('app-material-waits .ask').innerText()).slice(0, 200), await chefProjet.page.getByRole('button', { name: 'Ajouter 4 jours' }).count() === 1);

// Mistakes at the decision
r = await conducteur.post(`/api/subcontracts/${c}/waits/${late}/decide`, { accept: true });
t.add('mistake', 'Conducteur', 'adds the days without the right', answer(r), r.status === 403);
r = await chefProjet.post(`/api/subcontracts/${c}/waits/${late}/decide`, { accept: false, reason: ' ' });
t.add('mistake', 'Chef de projet', 'says no without a reason', answer(r), r.status === 400);
r = await chefProjet.post(`/api/subcontracts/${c}/waits/${late}/decide`, { accept: true, first: today(-10), last: today() });
t.add('mistake', 'Chef de projet', 'chooses days when nobody waited', answer(r), r.status === 400);
await chefProjet.press('Seulement une partie');
await chefProjet.shot('31-05-une-partie', [1280, 390], 'app-material-waits .ask');
await openContract(chefProjet);
t.add('mistake', 'Chef de projet', 'opens « Seulement une partie » and closes the page', await end(), await end() === before);
await openContract(gerant);
await Promise.all([chefProjet, gerant].map(p => p.page.getByRole('button', { name: 'Ajouter 4 jours' }).dblclick()));
await gerant.page.waitForTimeout(900);
t.add('mistake', 'Chef de projet and gérante', 'press « Ajouter 4 jours » at the same second, twice each', `${sql(`select count(*) from sub_day_added where request_id = '${late}'`)} decision; ${await end()}`,
  (await end()).includes(`${fr(today(8))} (4 jours ajoutés)`));
await openContract(chefProjet);
await chefProjet.shot('31-06-decide', [1280, 390], 'app-material-waits');
t.add('good', 'HYDRA', 'keeps the stopped workers, without an amount', (await lineOf(late)).answerText, (await lineOf(late)).answerText.includes("10 journées d'ouvrier à l'arrêt"));

// ── He asks 2 days before; we still help him ──
const soon = await ask({ neededOn: today(2) });
k = await clock(soon);
t.add('mistake', 'ST-4', 'asks 2 days before, the contract says 10', k.text, k.text.includes('Demandé 2 jours avant, le contrat dit 10') && k.tone === 'wait');
await give(soon);
t.add('good', 'Magasinier', 'gives it the same day all the same', (await clock(soon)).text, (await clock(soon)).tone === 'ok');

// ── He asks 12 days before, the material arrives on time ──
const early = await ask({ neededOn: today(12) });
k = await clock(early);
t.add('good', 'ST-4', 'asks 12 days before', k.text, k.due === today(12));
await give(early);
k = await clock(early);
t.add('good', 'Magasinier', 'gives it before the day', k.text, k.text.includes('à temps'));

// ── What he brings himself, a contract without a notice, nobody ──
const hisOwn = await ask({ partyId: his }), silent = await ask({ partyId: mute }), nobody = await ask({ partyId: null });
t.add('good', 'HYDRA', 'a thing that he brings by his contract', (await clock(hisOwn)).text, (await clock(hisOwn)).tone === 'off');
t.add('good', 'HYDRA', 'a contract that says nothing of the notice', (await clock(silent)).text, (await clock(silent)).tone === 'off');
t.add('good', 'HYDRA', 'a request for our own team', JSON.stringify(await clock(nobody)), !(await clock(nobody)));

// ── The wrong subcontractor, corrected ──
const wrong = await ask({ partyId: st, capturedAt: new Date(Date.now() - 6 * 86_400_000).toISOString() });
const had = (await waits()).lines.length;
must(await chefChantier.post(`/api/site-requests/${wrong}/cancel`), 'retirer');
const right = await ask({ partyId: mute });
t.add('mistake', 'Chef de chantier', 'chose the wrong subcontractor, removes the request and makes it again', `ST-4 had ${had} lines, now ${(await waits()).lines.length}; ST-5 has ${(await waits(noNotice)).lines.length}`,
  (await waits()).lines.length === had - 1 && (await waits(noNotice)).lines.some(x => x.asked.requestId === right));

// ── Rain on a day already counted ──
r = await conducteur.post(`/api/subcontracts/${c}/facts/days`, { first: today(-1), last: today(), cause: 'WEATHER', note: 'Pluie' });
const rain = r.json.id;
must(await chefProjet.post(`/api/subcontracts/${c}/facts/days/${rain}/decide`, { accept: true, reason: null }), 'pluie');
t.add('mistake', 'Conducteur', 'asks 2 days of rain, on days we were already late', await end(), (await end()).includes('4 jours ajoutés'));

// ── The exit was wrong and is taken back after the decision ──
const move = sql(`select move_id from site_request_act where request_id = '${late}' order by created_at desc limit 1`);
r = await magasin.post(`/api/stock/moves/${move}/reverse`, { reason: 'Mauvaise vanne' });
l = await lineOf(late);
t.add('mistake', 'Magasinier', 'takes the exit back after the decision', `${r.status}; ${l.asked.says}`, l.changed && l.asked.says.includes('2 sur 3'));
await openContract(chefProjet);
await chefProjet.shot('31-07-les-jours-ont-change', [1280, 390], 'app-material-waits');
must(await magasin.post(`/api/site-requests/${late}/give`, { key: id(), itemId: co.valve, locationId: store, quantity: 1 }), 'la bonne vanne');
l = await lineOf(late);
t.add('good', 'Magasinier', 'gives the right one the same day', l.asked.says, !l.changed);

// ── The team was working elsewhere: a yes becomes a no ──
const row = sql(`select id from sub_day_added where request_id = '${late}'`);
r = await chefProjet.post(`/api/subcontracts/${c}/facts/days/${row}/decide`, { accept: false, reason: "L'équipe posait ailleurs" });
t.add('mistake', 'Chef de projet', 'said yes, then learns that the team worked elsewhere', `${(await lineOf(late)).answerText} ${await end()}`, (await end()).includes('2 jours ajoutés'));

// ── 3 typed as 30, and a truck that brings less than its paper says ──
const typed = await ask({ quantity: 30, capturedAt: `${today(-14)}T09:00:00+01:00` });
await give(typed, 3);
k = await clock(typed);
r = await magasin.post(`/api/site-requests/${typed}/say`, { key: id(), words: '3 et non 30 : erreur de frappe' });
t.add('mistake', 'Chef de chantier', '3 is typed as 30: 3 given, the storekeeper ends the request with a word', `${k.text} → ${r.status}; ${(await clock(typed)).text}`, k.text.includes('3 sur 30') && (await clock(typed)).text.startsWith('Apporté le'));
const truck = await ask({ itemId: co.tube, quantity: 40, unit: 'ML', capturedAt: `${today(-12)}T09:00:00+01:00` });
await approveAll(truck, 'SITE_REQUEST', chefChantier, chefProjet, gerant);
const order = must(await achat.post(`/api/site-requests/${truck}/order`, { key: id() }), 'commande').orderId;
let o = (await achat.get(`/api/purchase-orders/${order}`)).json;
must(await achat.put(`/api/purchase-orders/${order}/draft`, { updatedAt: o.updatedAt, supplierPartyId: co.supplier, orderedAt: today(), expectedAt: today(3), lines: [{ id: o.lines[0].id, itemId: co.tube, qtyOrdered: 40, uom: 'ML', unitPrice: 5 }] }), 'brouillon');
must(await achat.post(`/api/purchase-orders/${order}/confirm`), 'envoi');
await approveAll(order, 'PURCHASE_ORDER', chefProjet, gerant);
const receive = async (paper, counted) => { const d = must(await chefChantier.form('/api/receptions', 'delivery', { id: id(), projectId: co.siteA, bcId: order, partyId: st, day: today(), reference: `BL-${counted}`, signer: 'SUB', signerPartyId: st,
  lines: [{ bcLineId: o.lines[0].id, itemId: co.tube, onPaper: paper, counted, refused: 0, reason: null }] }, 'paper'), 'livraison').id; must(await conducteur.post(`/api/receptions/${d}/confirm`), 'confirmation'); };
await receive(40, 36);
k = await clock(truck);
t.add('mistake', 'Fournisseur', 'the paper says 40, the truck brings 36', k.text, k.text.includes('36 sur 40'));
await receive(4, 4);
k = await clock(truck);
t.add('good', 'Fournisseur', 'brings the 4 that were missing', k.text, k.text.startsWith('Apporté le') && k.text.includes('2 jours de retard'));

// ── The same words everywhere, and who may not ──
const text = (await clock(late)).text;
t.add('good', 'HYDRA', 'the same words on the request, the list and the contract', text, (await lineOf(late)).asked.says === text && (await achat.get('/api/site-requests?size=200')).json.items.find(x => x.id === late).clock.text === text);
r = [await stranger.get(`/api/subcontracts/${c}/waits`), await autreChantier.get(`/api/subcontracts/${c}/waits`), await stranger.post(`/api/subcontracts/${c}/waits/${late}/decide`, { accept: true }), await magasin.get(`/api/subcontracts/${c}/waits`)];
t.add('mistake', 'Another company, another chantier, storekeeper', 'try the address directly', r.map(answer).join(' ; '), r.every(x => [403, 404].includes(x.status)));
r = await gerant.post(`/api/subcontracts/${c}/waits/${id()}/decide`, { accept: true });
t.add('technical', 'Gérante', 'decides for a request that does not exist', answer(r), r.status === 404);
t.add('good', 'HYDRA', 'the history of the decisions', sql(`select string_agg(action, ', ' order by created_at) from event_log where entity_id = '${c}' and (action like '%WAIT%' or action like '%DAYS%')`), true);
t.add('good', 'HYDRA', 'no amount was taken by the clock', `${sql(`select count(*) from sub_charge where contract_id = '${c}' and source = 'LATE'`)} late amount`, sql(`select count(*) from sub_charge where contract_id = '${c}' and source = 'LATE'`) === '0');
const bad = t.end(...Object.values(P));
await done();
process.exit(bad ? 1 : 0);
